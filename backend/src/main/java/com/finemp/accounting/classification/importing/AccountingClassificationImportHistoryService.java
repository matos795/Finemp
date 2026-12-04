package com.finemp.accounting.classification.importing;

import static com.finemp.accounting.classification.importing.GestaoClassificationImportException.Reason.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.classification.AccountingAccountClassification;
import com.finemp.accounting.classification.AccountingAccountClassificationRepository;
import com.finemp.accounting.classification.DreClassification;
import com.finemp.accounting.classification.DreClassificationRepository;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class AccountingClassificationImportHistoryService {
    private final AccountingClassificationImportBatchRepository batches;
    private final AccountingClassificationImportChangeRepository changes;
    private final AccountingAccountClassificationRepository classifications;
    private final DreClassificationRepository catalog;
    private final CompanyPermissionAuthorizationService permissions;
    private final Clock clock;

    public AccountingClassificationImportHistoryService(
            AccountingClassificationImportBatchRepository batches,
            AccountingClassificationImportChangeRepository changes,
            AccountingAccountClassificationRepository classifications,
            DreClassificationRepository catalog,
            CompanyPermissionAuthorizationService permissions,
            Clock clock) {
        this.batches = batches;
        this.changes = changes;
        this.classifications = classifications;
        this.catalog = catalog;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional
    public UUID recordApplied(
            UUID actorId,
            UUID companyId,
            UUID accountingSourceId,
            String fileSha256,
            int classifiedCount,
            int reclassifiedCount,
            Collection<ChangeDraft> drafts) {
        Objects.requireNonNull(actorId);
        Objects.requireNonNull(companyId);
        Objects.requireNonNull(accountingSourceId);
        if (fileSha256 == null || !fileSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid import file hash.");
        }
        if (classifiedCount < 0 || reclassifiedCount < 0 || drafts == null) {
            throw new IllegalArgumentException("Invalid import audit counters.");
        }

        var uniqueAccounts = new HashSet<UUID>();
        int classifiedDrafts = 0;
        int reclassifiedDrafts = 0;
        for (var draft : drafts) {
            if (draft == null || !uniqueAccounts.add(draft.accountingAccountId())) {
                throw new IllegalArgumentException("Duplicate import audit account.");
            }
            if (draft.action() == AccountingClassificationImportAction.CLASSIFIED) classifiedDrafts++;
            if (draft.action() == AccountingClassificationImportAction.RECLASSIFIED) reclassifiedDrafts++;
        }
        if (classifiedDrafts != classifiedCount || reclassifiedDrafts != reclassifiedCount) {
            throw new IllegalArgumentException("Import audit counters do not match changes.");
        }

        var batch = batches.save(new AccountingClassificationImportBatch(
                companyId,
                accountingSourceId,
                fileSha256,
                actorId,
                clock.instant(),
                classifiedCount,
                reclassifiedCount));

        if (!drafts.isEmpty()) {
            changes.saveAll(drafts.stream()
                    .map(draft -> new AccountingClassificationImportChange(
                            batch,
                            draft.accountingAccountId(),
                            draft.previousDreClassificationId(),
                            draft.appliedDreClassificationId(),
                            draft.appliedClassificationVersion(),
                            draft.action()))
                    .toList());
        }
        return batch.getId();
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccountingClassificationImportBatchResponse> list(
            UUID actorId,
            UUID companyId,
            int page,
            int size) {
        authorize(actorId, companyId);
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Invalid import history page.");
        }
        var pageable = PageRequest.of(
                page,
                size,
                Sort.by("appliedAt").descending().and(Sort.by("id").descending()));
        return PagedResponse.from(
                batches.findAllByCompanyId(companyId, pageable),
                AccountingClassificationImportBatchResponse::from);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AccountingClassificationImportBatchResponse revert(
            UUID actorId,
            UUID companyId,
            UUID batchId) {
        authorize(actorId, companyId);
        if (batchId == null) {
            throw failure(IMPORT_BATCH_NOT_FOUND, "Importação não encontrada.");
        }

        var batch = batches.findLockedByIdAndCompanyId(batchId, companyId)
                .orElseThrow(() -> failure(IMPORT_BATCH_NOT_FOUND, "Importação não encontrada."));

        if (batch.getStatus() != AccountingClassificationImportBatchStatus.APPLIED) {
            throw failure(IMPORT_ALREADY_REVERTED, "Esta importação já foi desfeita.");
        }

        var batchChanges = changes.findAllByBatchIdOrderById(batchId);
        if (batchChanges.isEmpty()) {
            batch.markReverted(actorId, clock.instant());
            batches.flush();
            return AccountingClassificationImportBatchResponse.from(batch);
        }

        var accountIds = batchChanges.stream()
                .map(AccountingClassificationImportChange::getAccountingAccountId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        var previousIds = batchChanges.stream()
                .map(AccountingClassificationImportChange::getPreviousDreClassificationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        var previousById = previousIds.isEmpty()
                ? Map.<UUID, DreClassification>of()
                : catalog.findAllByIdForUpdate(previousIds).stream()
                        .collect(Collectors.toMap(DreClassification::getId, Function.identity()));

        var currentByAccount = classifications.findAllLockedByAccountingAccountIdIn(accountIds).stream()
                .collect(Collectors.toMap(
                        item -> item.getAccountingAccount().getId(),
                        Function.identity()));

        // Fail closed before making the first mutation.
        for (var change : batchChanges) {
            var current = currentByAccount.get(change.getAccountingAccountId());
            if (!matchesAppliedState(batch, change, current)) {
                throw failure(
                        IMPORT_REVERT_CONFLICT,
                        "Uma ou mais contas foram alteradas após a importação. O lote não foi desfeito.");
            }
            if (change.getAction() == AccountingClassificationImportAction.RECLASSIFIED
                    && !previousById.containsKey(change.getPreviousDreClassificationId())) {
                throw failure(
                        IMPORT_REVERT_CONFLICT,
                        "A classificação anterior não está mais disponível. O lote não foi desfeito.");
            }
        }

        for (var change : batchChanges) {
            var current = currentByAccount.get(change.getAccountingAccountId());
            if (change.getAction() == AccountingClassificationImportAction.CLASSIFIED) {
                classifications.delete(current);
            } else {
                current.reclassify(previousById.get(change.getPreviousDreClassificationId()));
            }
        }
        classifications.flush();

        batch.markReverted(actorId, clock.instant());
        batches.flush();
        return AccountingClassificationImportBatchResponse.from(batch);
    }

    private boolean matchesAppliedState(
            AccountingClassificationImportBatch batch,
            AccountingClassificationImportChange change,
            AccountingAccountClassification current) {
        if (current == null || current.getClassification() == null) return false;
        if (!change.getAppliedDreClassificationId().equals(current.getClassification().getId())) return false;
        if (change.getAppliedClassificationVersion() != current.getVersion()) return false;
        return batch.getAccountingSourceId().equals(
                current.getAccountingAccount().getAccountingSource().getId());
    }

    private void authorize(UUID actorId, UUID companyId) {
        if (actorId == null || companyId == null
                || !permissions.hasFreshPermission(
                        actorId,
                        companyId,
                        CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private GestaoClassificationImportException failure(
            GestaoClassificationImportException.Reason reason,
            String message) {
        return new GestaoClassificationImportException(reason, message);
    }

    public record ChangeDraft(
            UUID accountingAccountId,
            UUID previousDreClassificationId,
            UUID appliedDreClassificationId,
            long appliedClassificationVersion,
            AccountingClassificationImportAction action) {
        public ChangeDraft {
            Objects.requireNonNull(accountingAccountId);
            Objects.requireNonNull(appliedDreClassificationId);
            if (appliedClassificationVersion < 0) {
                throw new IllegalArgumentException("Invalid applied classification version.");
            }
            Objects.requireNonNull(action);
            if (action == AccountingClassificationImportAction.CLASSIFIED
                    && previousDreClassificationId != null) {
                throw new IllegalArgumentException("A new classification has no previous classification.");
            }
            if (action == AccountingClassificationImportAction.RECLASSIFIED
                    && previousDreClassificationId == null) {
                throw new IllegalArgumentException("A reclassification requires the previous classification.");
            }
        }
    }
}
