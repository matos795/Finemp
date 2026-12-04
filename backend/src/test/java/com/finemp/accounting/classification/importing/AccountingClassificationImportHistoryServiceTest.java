package com.finemp.accounting.classification.importing;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.account.AccountingAccount;
import com.finemp.accounting.classification.*;
import com.finemp.accounting.source.AccountingSource;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountingClassificationImportHistoryServiceTest {
    private final AccountingClassificationImportBatchRepository batches =
            mock(AccountingClassificationImportBatchRepository.class);
    private final AccountingClassificationImportChangeRepository changes =
            mock(AccountingClassificationImportChangeRepository.class);
    private final AccountingAccountClassificationRepository classifications =
            mock(AccountingAccountClassificationRepository.class);
    private final DreClassificationRepository catalog = mock(DreClassificationRepository.class);
    private final CompanyPermissionAuthorizationService permissions =
            mock(CompanyPermissionAuthorizationService.class);
    private final Instant now = Instant.parse("2026-12-01T18:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final AccountingClassificationImportHistoryService service =
            new AccountingClassificationImportHistoryService(
                    batches, changes, classifications, catalog, permissions, clock);

    private final UUID actorId = UUID.randomUUID();
    private final UUID companyId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final UUID batchId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UUID appliedId = UUID.randomUUID();
    private final long appliedVersion = 4L;

    @BeforeEach
    void prepare() {
        when(permissions.hasFreshPermission(
                actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);
    }

    @Test
    void shouldRevertNewClassificationWhenAccountStillMatchesImportedState() {
        var batch = batch(AccountingClassificationImportBatchStatus.APPLIED);
        var change = change(AccountingClassificationImportAction.CLASSIFIED, null, appliedId, appliedVersion);
        var current = currentClassification(appliedId, appliedVersion);

        when(batches.findLockedByIdAndCompanyId(batchId, companyId)).thenReturn(Optional.of(batch));
        when(changes.findAllByBatchIdOrderById(batchId)).thenReturn(List.of(change));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection()))
                .thenReturn(List.of(current));

        var response = service.revert(actorId, companyId, batchId);

        verify(classifications).delete(current);
        verify(classifications).flush();
        verify(batch).markReverted(actorId, now);
        verify(batches).flush();
        assertThat(response).isNotNull();
    }

    @Test
    void shouldRestorePreviousClassificationForReclassifiedAccount() {
        UUID previousId = UUID.randomUUID();
        var batch = batch(AccountingClassificationImportBatchStatus.APPLIED);
        var change = change(AccountingClassificationImportAction.RECLASSIFIED, previousId, appliedId, appliedVersion);
        var current = currentClassification(appliedId, appliedVersion);
        var previous = mock(DreClassification.class);
        when(previous.getId()).thenReturn(previousId);

        when(batches.findLockedByIdAndCompanyId(batchId, companyId)).thenReturn(Optional.of(batch));
        when(changes.findAllByBatchIdOrderById(batchId)).thenReturn(List.of(change));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection()))
                .thenReturn(List.of(current));
        when(catalog.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(previous));

        service.revert(actorId, companyId, batchId);

        var lockOrder = inOrder(catalog, classifications);
        lockOrder.verify(catalog).findAllByIdForUpdate(anyCollection());
        lockOrder.verify(classifications).findAllLockedByAccountingAccountIdIn(anyCollection());

        verify(current).reclassify(previous);
        verify(classifications, never()).delete(current);
        verify(batch).markReverted(actorId, now);
    }

    @Test
    void shouldAbortRollbackWhenAccountReturnedToSameTargetAfterLaterEdit() {
        var batch = batch(AccountingClassificationImportBatchStatus.APPLIED);
        var change = change(
                AccountingClassificationImportAction.CLASSIFIED,
                null,
                appliedId,
                appliedVersion);
        var current = currentClassification(appliedId, appliedVersion + 2);

        when(batches.findLockedByIdAndCompanyId(batchId, companyId)).thenReturn(Optional.of(batch));
        when(changes.findAllByBatchIdOrderById(batchId)).thenReturn(List.of(change));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection()))
                .thenReturn(List.of(current));

        assertThatThrownBy(() -> service.revert(actorId, companyId, batchId))
                .isInstanceOfSatisfying(
                        GestaoClassificationImportException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(GestaoClassificationImportException.Reason.IMPORT_REVERT_CONFLICT));

        verify(classifications, never()).delete(any());
        verify(batch, never()).markReverted(any(), any());
    }

    @Test
    void shouldAbortWholeRollbackWhenAccountChangedAfterImport() {
        var batch = batch(AccountingClassificationImportBatchStatus.APPLIED);
        var change = change(AccountingClassificationImportAction.CLASSIFIED, null, appliedId, appliedVersion);
        var current = currentClassification(UUID.randomUUID(), appliedVersion);

        when(batches.findLockedByIdAndCompanyId(batchId, companyId)).thenReturn(Optional.of(batch));
        when(changes.findAllByBatchIdOrderById(batchId)).thenReturn(List.of(change));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection()))
                .thenReturn(List.of(current));

        assertThatThrownBy(() -> service.revert(actorId, companyId, batchId))
                .isInstanceOfSatisfying(
                        GestaoClassificationImportException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(GestaoClassificationImportException.Reason.IMPORT_REVERT_CONFLICT));

        verify(classifications, never()).delete(any());
        verify(classifications, never()).flush();
        verify(batch, never()).markReverted(any(), any());
    }

    @Test
    void shouldRejectSecondRollback() {
        var batch = batch(AccountingClassificationImportBatchStatus.REVERTED);
        when(batches.findLockedByIdAndCompanyId(batchId, companyId)).thenReturn(Optional.of(batch));

        assertThatThrownBy(() -> service.revert(actorId, companyId, batchId))
                .isInstanceOfSatisfying(
                        GestaoClassificationImportException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(GestaoClassificationImportException.Reason.IMPORT_ALREADY_REVERTED));

        verifyNoInteractions(changes, classifications);
    }

    private AccountingClassificationImportBatch batch(AccountingClassificationImportBatchStatus status) {
        var batch = mock(AccountingClassificationImportBatch.class);
        when(batch.getId()).thenReturn(batchId);
        when(batch.getCompanyId()).thenReturn(companyId);
        when(batch.getAccountingSourceId()).thenReturn(sourceId);
        when(batch.getStatus()).thenReturn(status);
        when(batch.getFileSha256()).thenReturn("a".repeat(64));
        when(batch.getAppliedAt()).thenReturn(now.minusSeconds(60));
        when(batch.getClassifiedCount()).thenReturn(1);
        when(batch.getReclassifiedCount()).thenReturn(0);
        return batch;
    }

    private AccountingClassificationImportChange change(
            AccountingClassificationImportAction action,
            UUID previousId,
            UUID appliedId,
            long version) {
        var change = mock(AccountingClassificationImportChange.class);
        when(change.getAccountingAccountId()).thenReturn(accountId);
        when(change.getAction()).thenReturn(action);
        when(change.getPreviousDreClassificationId()).thenReturn(previousId);
        when(change.getAppliedDreClassificationId()).thenReturn(appliedId);
        when(change.getAppliedClassificationVersion()).thenReturn(version);
        return change;
    }

    private AccountingAccountClassification currentClassification(UUID classificationId, long version) {
        var source = mock(AccountingSource.class);
        when(source.getId()).thenReturn(sourceId);

        var account = mock(AccountingAccount.class);
        when(account.getId()).thenReturn(accountId);
        when(account.getAccountingSource()).thenReturn(source);

        var target = mock(DreClassification.class);
        when(target.getId()).thenReturn(classificationId);

        var current = mock(AccountingAccountClassification.class);
        when(current.getAccountingAccount()).thenReturn(account);
        when(current.getClassification()).thenReturn(target);
        when(current.getVersion()).thenReturn(version);
        return current;
    }
}
