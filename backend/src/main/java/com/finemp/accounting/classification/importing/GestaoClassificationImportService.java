package com.finemp.accounting.classification.importing;

import static com.finemp.accounting.classification.importing.GestaoClassificationImportException.Reason.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.account.AccountingAccount;
import com.finemp.accounting.account.AccountingAccountRepository;
import com.finemp.accounting.classification.AccountingAccountClassification;
import com.finemp.accounting.classification.AccountingAccountClassificationRepository;
import com.finemp.accounting.classification.DreClassification;
import com.finemp.accounting.classification.DreClassificationRepository;
import com.finemp.accounting.fileimport.AccountingFileHash;
import com.finemp.accounting.source.AccountingSource;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GestaoClassificationImportService {
    private static final int PREVIEW_ROW_LIMIT = 250;

    private final GestaoPlanoQWorkbookReader reader;
    private final AccountingSourceRepository sources;
    private final CompanyPermissionAuthorizationService permissions;
    private final AccountingAccountRepository accounts;
    private final AccountingAccountClassificationRepository classifications;
    private final DreClassificationRepository catalog;
    private final AccountingClassificationImportHistoryService history;

    public GestaoClassificationImportService(
            GestaoPlanoQWorkbookReader reader,
            AccountingSourceRepository sources,
            CompanyPermissionAuthorizationService permissions,
            AccountingAccountRepository accounts,
            AccountingAccountClassificationRepository classifications,
            DreClassificationRepository catalog,
            AccountingClassificationImportHistoryService history) {
        this.reader = reader;
        this.sources = sources;
        this.permissions = permissions;
        this.accounts = accounts;
        this.classifications = classifications;
        this.catalog = catalog;
        this.history = history;
    }

    @Transactional(readOnly = true)
    public GestaoClassificationPreviewResponse preview(
            UUID actorId,
            UUID companyId,
            UUID accountingSourceId,
            byte[] content) {
        authorize(actorId, companyId);
        AccountingSource source = requireSource(companyId, accountingSourceId);
        GestaoPlanoQWorkbook workbook = reader.read(content);
        String fileSha256 = AccountingFileHash.sha256(content);
        return analyze(source, fileSha256, workbook, false).response();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GestaoClassificationImportReceipt confirm(
            UUID actorId,
            UUID companyId,
            UUID accountingSourceId,
            String expectedFileSha256,
            String expectedPreviewFingerprint,
            boolean allowReclassification,
            byte[] content) {
        authorize(actorId, companyId);
        AccountingSource source = requireSource(companyId, accountingSourceId);
        GestaoPlanoQWorkbook workbook = reader.read(content);
        String fileSha256 = AccountingFileHash.sha256(content);

        if (expectedFileSha256 == null || !expectedFileSha256.matches("[0-9a-f]{64}")
                || !expectedFileSha256.equals(fileSha256)) {
            throw failure(PREVIEW_FILE_MISMATCH,
                    "O arquivo da confirmação é diferente do arquivo pré-visualizado.");
        }

        Analysis analysis = analyze(source, fileSha256, workbook, true);
        if (expectedPreviewFingerprint == null
                || !expectedPreviewFingerprint.matches("[0-9a-f]{64}")
                || !expectedPreviewFingerprint.equals(analysis.response().previewFingerprint())) {
            throw failure(PREVIEW_CHANGED,
                    "As classificações mudaram desde a pré-visualização. Gere um novo preview.");
        }
        if (analysis.response().blockingIssueCount() > 0) {
            throw failure(BLOCKING_ISSUES,
                    "O arquivo possui conflitos que precisam ser corrigidos antes da confirmação.");
        }
        if (analysis.response().wouldReclassifyCount() > 0 && !allowReclassification) {
            throw failure(RECLASSIFICATION_CONFIRMATION_REQUIRED,
                    "A importação contém reclassificações e exige confirmação explícita.");
        }

        Map<Triple, DreClassification> resolvedCatalog = new HashMap<>(analysis.catalog());
        var missingTriples = analysis.mappings().stream()
                .filter(mapping -> mapping.account() != null)
                .filter(mapping -> mapping.status() == GestaoClassificationImportStatus.READY
                        || mapping.status() == GestaoClassificationImportStatus.WOULD_RECLASSIFY)
                .map(ResolvedMapping::target)
                .filter(Objects::nonNull)
                .filter(triple -> !resolvedCatalog.containsKey(triple))
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        int createdCatalogEntries = 0;
        var orderedMissingTriples = missingTriples.stream()
                .sorted(Comparator.comparing(Triple::canonical))
                .toList();
        for (var triple : orderedMissingTriples) {
            int inserted = catalog.insertIfAbsent(
                    UUID.randomUUID(),
                    triple.dre(),
                    triple.dreOpen(),
                    triple.ebitda());
            createdCatalogEntries += inserted;
            var resolved = catalog
                    .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                            triple.dre(),
                            triple.dreOpen(),
                            triple.ebitda())
                    .orElseThrow(() -> failure(
                            PREVIEW_CHANGED,
                            "Catálogo DRE mudou durante a confirmação."));
            resolvedCatalog.put(triple, resolved);
        }

        var changed = new ArrayList<AccountingAccountClassification>();
        var auditSeeds = new ArrayList<AppliedClassificationAudit>();
        int classified = 0;
        int reclassified = 0;

        for (var mapping : analysis.mappings()) {
            if (mapping.status() == GestaoClassificationImportStatus.READY) {
                var target = resolvedCatalog.get(mapping.target());
                if (target == null || target.getId() == null) {
                    throw failure(PREVIEW_CHANGED, "Catálogo DRE mudou durante a confirmação.");
                }
                var applied = new AccountingAccountClassification(mapping.account(), target);
                changed.add(applied);
                auditSeeds.add(new AppliedClassificationAudit(
                        applied,
                        null,
                        AccountingClassificationImportAction.CLASSIFIED));
                classified++;
            } else if (mapping.status() == GestaoClassificationImportStatus.WOULD_RECLASSIFY) {
                var target = resolvedCatalog.get(mapping.target());
                if (target == null) throw failure(PREVIEW_CHANGED, "Catálogo DRE mudou durante a confirmação.");
                var previous = mapping.current().getClassification();
                if (previous == null || previous.getId() == null || target.getId() == null) {
                    throw failure(PREVIEW_CHANGED, "Classificação anterior mudou durante a confirmação.");
                }
                mapping.current().reclassify(target);
                changed.add(mapping.current());
                auditSeeds.add(new AppliedClassificationAudit(
                        mapping.current(),
                        previous.getId(),
                        AccountingClassificationImportAction.RECLASSIFIED));
                reclassified++;
            }
        }

        if (!changed.isEmpty()) {
            classifications.saveAllAndFlush(changed);
        }

        var auditChanges = auditSeeds.stream()
                .map(seed -> {
                    var applied = seed.classification();
                    if (applied.getClassification() == null
                            || applied.getClassification().getId() == null) {
                        throw failure(PREVIEW_CHANGED, "Classificação aplicada mudou durante a confirmação.");
                    }
                    return new AccountingClassificationImportHistoryService.ChangeDraft(
                            applied.getAccountingAccount().getId(),
                            seed.previousDreClassificationId(),
                            applied.getClassification().getId(),
                            applied.getVersion(),
                            seed.action());
                })
                .toList();

        UUID batchId = history.recordApplied(
                actorId,
                companyId,
                accountingSourceId,
                fileSha256,
                classified,
                reclassified,
                auditChanges);

        return new GestaoClassificationImportReceipt(
                batchId,
                accountingSourceId,
                fileSha256,
                classified,
                reclassified,
                analysis.response().alreadyMatchedCount(),
                analysis.response().accountNotFoundCount(),
                createdCatalogEntries);
    }

    private Analysis analyze(
            AccountingSource source,
            String fileSha256,
            GestaoPlanoQWorkbook workbook,
            boolean locking) {
        PreparedRows prepared = prepareRows(workbook.rows());

        Set<String> accountKeys = prepared.rows().stream()
                .filter(row -> row.valid())
                .map(PreparedRow::accountKey)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        List<AccountingAccount> loadedAccounts = accountKeys.isEmpty()
                ? List.of()
                : locking
                        ? accounts.findAllLockedByAccountingSourceIdAndAccountKeyIn(source.getId(), accountKeys)
                        : accounts.findAllByAccountingSourceIdAndAccountKeyIn(source.getId(), accountKeys);

        Map<String, List<AccountingAccount>> accountsByKey = new HashMap<>();
        for (var account : loadedAccounts) {
            accountsByKey.computeIfAbsent(normalizeAccountKey(account.getAccountKey()), ignored -> new ArrayList<>())
                    .add(account);
        }

        Map<Triple, DreClassification> catalogByTriple = new HashMap<>();
        for (var classification : locking ? catalog.findAllForUpdate() : catalog.findAll()) {
            catalogByTriple.put(Triple.from(classification), classification);
        }

        List<UUID> accountIds = loadedAccounts.stream().map(AccountingAccount::getId).toList();
        List<AccountingAccountClassification> loadedClassifications = accountIds.isEmpty()
                ? List.of()
                : locking
                        ? classifications.findAllLockedByAccountingAccountIdIn(accountIds)
                        : classifications.findAllByAccountingAccountIdIn(accountIds);

        Map<UUID, AccountingAccountClassification> classificationByAccount = new HashMap<>();
        for (var classification : loadedClassifications) {
            classificationByAccount.put(classification.getAccountingAccount().getId(), classification);
        }

        var mappings = new ArrayList<ResolvedMapping>();
        var newCatalogTriples = new HashSet<Triple>();

        for (var row : prepared.rows()) {
            Triple target = row.valid() ? row.triple() : null;
            if (!row.valid()) {
                mappings.add(new ResolvedMapping(
                        row.sourceRow(), row.accountKey(), null, null, target,
                        GestaoClassificationImportStatus.INVALID_CLASSIFICATION,
                        false));
                continue;
            }
            if (prepared.conflictingKeys().contains(row.accountKey())) {
                mappings.add(new ResolvedMapping(
                        row.sourceRow(), row.accountKey(), null, null, target,
                        GestaoClassificationImportStatus.CONFLICTING_DUPLICATE,
                        false));
                continue;
            }

            var candidates = accountsByKey.getOrDefault(row.accountKey(), List.of());
            if (candidates.isEmpty()) {
                mappings.add(new ResolvedMapping(
                        row.sourceRow(), row.accountKey(), null, null, target,
                        GestaoClassificationImportStatus.ACCOUNT_NOT_FOUND,
                        false));
                continue;
            }
            if (candidates.size() > 1) {
                mappings.add(new ResolvedMapping(
                        row.sourceRow(), row.accountKey(), null, null, target,
                        GestaoClassificationImportStatus.AMBIGUOUS_ACCOUNT_KEY,
                        false));
                continue;
            }

            AccountingAccount account = candidates.getFirst();
            AccountingAccountClassification current = classificationByAccount.get(account.getId());
            GestaoClassificationImportStatus status;
            var targetClassification = catalogByTriple.get(target);
            if (current != null && target.equals(Triple.from(current))) {
                status = GestaoClassificationImportStatus.ALREADY_MATCHED;
            } else if (targetClassification != null && !targetClassification.isActive()) {
                status = GestaoClassificationImportStatus.INACTIVE_CLASSIFICATION;
            } else if (current == null) {
                status = GestaoClassificationImportStatus.READY;
            } else {
                status = GestaoClassificationImportStatus.WOULD_RECLASSIFY;
            }

            boolean newCatalog = (status == GestaoClassificationImportStatus.READY
                    || status == GestaoClassificationImportStatus.WOULD_RECLASSIFY)
                    && !catalogByTriple.containsKey(target);
            if (newCatalog) newCatalogTriples.add(target);
            mappings.add(new ResolvedMapping(
                    row.sourceRow(), row.accountKey(), account, current, target, status, newCatalog));
        }

        String fingerprint = fingerprint(source.getId(), fileSha256, workbook.rows().size(),
                prepared.duplicateRowsIgnored(), mappings);

        int ready = count(mappings, GestaoClassificationImportStatus.READY);
        int already = count(mappings, GestaoClassificationImportStatus.ALREADY_MATCHED);
        int reclassify = count(mappings, GestaoClassificationImportStatus.WOULD_RECLASSIFY);
        int notFound = count(mappings, GestaoClassificationImportStatus.ACCOUNT_NOT_FOUND);
        int invalid = count(mappings, GestaoClassificationImportStatus.INVALID_CLASSIFICATION);
        int inactive = count(mappings, GestaoClassificationImportStatus.INACTIVE_CLASSIFICATION);
        int conflicts = count(mappings, GestaoClassificationImportStatus.CONFLICTING_DUPLICATE);
        int ambiguous = count(mappings, GestaoClassificationImportStatus.AMBIGUOUS_ACCOUNT_KEY);
        int blocking = invalid + inactive + conflicts + ambiguous;

        var previewRows = mappings.stream()
                .sorted(Comparator.comparingInt(ResolvedMapping::sourceRow))
                .limit(PREVIEW_ROW_LIMIT)
                .map(mapping -> previewRow(mapping, catalogByTriple))
                .toList();

        var response = new GestaoClassificationPreviewResponse(
                GestaoClassificationPreviewResponse.PROFILE,
                source.getId(),
                fileSha256,
                fingerprint,
                workbook.rows().size(),
                mappings.size(),
                prepared.duplicateRowsIgnored(),
                ready,
                already,
                reclassify,
                notFound,
                invalid,
                conflicts,
                ambiguous,
                newCatalogTriples.size(),
                blocking,
                previewRows);
        return new Analysis(response, mappings, catalogByTriple);
    }

    private PreparedRows prepareRows(List<GestaoPlanoQRow> sourceRows) {
        var unique = new LinkedHashMap<String, PreparedRow>();
        var invalid = new ArrayList<PreparedRow>();
        var conflicts = new HashSet<String>();
        int duplicateRowsIgnored = 0;

        for (var row : sourceRows) {
            String key = normalizeAccountKey(row.accountKey());
            Triple triple = Triple.of(row.dreClassification(), row.dreOpenClassification(), row.ebitdaClassification());
            boolean valid = !key.isBlank()
                    && key.codePointCount(0, key.length()) <= 255
                    && triple.valid();
            var prepared = new PreparedRow(row.sourceRow(), key, triple, valid);
            if (!valid) {
                invalid.add(prepared);
                continue;
            }

            var previous = unique.putIfAbsent(key, prepared);
            if (previous == null) continue;
            if (previous.triple().equals(triple)) {
                duplicateRowsIgnored++;
            } else {
                conflicts.add(key);
            }
        }

        var rows = new ArrayList<PreparedRow>(unique.values());
        rows.addAll(invalid);
        rows.sort(Comparator.comparingInt(PreparedRow::sourceRow));
        return new PreparedRows(rows, conflicts, duplicateRowsIgnored);
    }

    private GestaoClassificationPreviewRow previewRow(
            ResolvedMapping mapping,
            Map<Triple, DreClassification> catalogByTriple) {
        Triple current = mapping.current() == null ? null : Triple.from(mapping.current());
        Triple target = mapping.target();
        return new GestaoClassificationPreviewRow(
                mapping.sourceRow(),
                mapping.accountKey(),
                mapping.account() == null ? null : mapping.account().getId(),
                mapping.account() == null ? null : mapping.account().getDescription(),
                current == null ? null : current.dre(),
                current == null ? null : current.dreOpen(),
                current == null ? null : current.ebitda(),
                target == null ? null : target.dre(),
                target == null ? null : target.dreOpen(),
                target == null ? null : target.ebitda(),
                mapping.status(),
                mapping.newCatalogEntry()
                        || (target != null
                                && mapping.account() != null
                                && !catalogByTriple.containsKey(target)
                                && mapping.status() != GestaoClassificationImportStatus.ACCOUNT_NOT_FOUND));
    }

    private int count(List<ResolvedMapping> mappings, GestaoClassificationImportStatus status) {
        return (int) mappings.stream().filter(mapping -> mapping.status() == status).count();
    }

    private String fingerprint(
            UUID sourceId,
            String fileSha256,
            int totalRows,
            int duplicateRowsIgnored,
            List<ResolvedMapping> mappings) {
        var canonical = new StringBuilder()
                .append(sourceId).append('|')
                .append(fileSha256).append('|')
                .append(totalRows).append('|')
                .append(duplicateRowsIgnored).append('\n');

        mappings.stream()
                .sorted(Comparator.comparingInt(ResolvedMapping::sourceRow))
                .forEach(mapping -> {
                    Triple current = mapping.current() == null ? null : Triple.from(mapping.current());
                    canonical.append(mapping.sourceRow()).append('|')
                            .append(mapping.accountKey()).append('|')
                            .append(mapping.account() == null ? "-" : mapping.account().getId()).append('|')
                            .append(current == null ? "-" : current.canonical()).append('|')
                            .append(mapping.target() == null ? "-" : mapping.target().canonical()).append('|')
                            .append(mapping.status()).append('\n');
                });
        return sha256(canonical.toString().getBytes(StandardCharsets.UTF_8));
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void authorize(UUID actorId, UUID companyId) {
        if (actorId == null || companyId == null
                || !permissions.hasFreshPermission(
                        actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private AccountingSource requireSource(UUID companyId, UUID sourceId) {
        if (sourceId == null) throw failure(SOURCE_NOT_AVAILABLE, "Fonte contábil inválida.");
        var source = sources.findById(sourceId)
                .filter(candidate -> candidate.isActive()
                        && candidate.getType() == AccountingSourceType.QUESTOR
                        && candidate.getCompany().getId().equals(companyId))
                .orElseThrow(() -> failure(SOURCE_NOT_AVAILABLE,
                        "Fonte Questor não disponível para esta empresa."));
        return source;
    }

    private String normalizeAccountKey(String value) {
        if (value == null) return "";
        return value.strip().replaceAll("\\s*\\.\\s*", ".");
    }

    private GestaoClassificationImportException failure(
            GestaoClassificationImportException.Reason reason,
            String message) {
        return new GestaoClassificationImportException(reason, message);
    }

    private record Triple(String dre, String dreOpen, String ebitda) {
        static Triple of(String dre, String dreOpen, String ebitda) {
            return new Triple(clean(dre), clean(dreOpen), clean(ebitda));
        }

        static Triple from(DreClassification classification) {
            return of(
                    classification.getDreClassification(),
                    classification.getDreOpenClassification(),
                    classification.getEbitdaClassification());
        }

        static Triple from(AccountingAccountClassification classification) {
            return of(
                    classification.getDreClassification(),
                    classification.getDreOpenClassification(),
                    classification.getEbitdaClassification());
        }

        boolean valid() {
            return validLevel(dre) && validLevel(dreOpen) && validLevel(ebitda);
        }

        String canonical() {
            return dre + "\u001f" + dreOpen + "\u001f" + ebitda;
        }

        private static String clean(String value) {
            return value == null ? "" : value.strip();
        }

        private static boolean validLevel(String value) {
            return !value.isBlank() && value.codePointCount(0, value.length()) <= 255;
        }
    }

    private record PreparedRow(int sourceRow, String accountKey, Triple triple, boolean valid) { }
    private record PreparedRows(
            List<PreparedRow> rows,
            Set<String> conflictingKeys,
            int duplicateRowsIgnored) { }
    private record AppliedClassificationAudit(
            AccountingAccountClassification classification,
            UUID previousDreClassificationId,
            AccountingClassificationImportAction action) { }

    private record ResolvedMapping(
            int sourceRow,
            String accountKey,
            AccountingAccount account,
            AccountingAccountClassification current,
            Triple target,
            GestaoClassificationImportStatus status,
            boolean newCatalogEntry) { }
    private record Analysis(
            GestaoClassificationPreviewResponse response,
            List<ResolvedMapping> mappings,
            Map<Triple, DreClassification> catalog) { }
}
