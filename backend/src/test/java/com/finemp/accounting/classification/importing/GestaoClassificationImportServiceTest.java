package com.finemp.accounting.classification.importing;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.account.AccountingAccount;
import com.finemp.accounting.account.AccountingAccountRepository;
import com.finemp.accounting.classification.AccountingAccountClassification;
import com.finemp.accounting.classification.AccountingAccountClassificationRepository;
import com.finemp.accounting.classification.DreClassification;
import com.finemp.accounting.classification.DreClassificationRepository;
import com.finemp.accounting.source.AccountingSource;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.company.Company;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GestaoClassificationImportServiceTest {
    private final GestaoPlanoQWorkbookReader reader = mock(GestaoPlanoQWorkbookReader.class);
    private final AccountingSourceRepository sources = mock(AccountingSourceRepository.class);
    private final CompanyPermissionAuthorizationService permissions =
            mock(CompanyPermissionAuthorizationService.class);
    private final AccountingAccountRepository accounts = mock(AccountingAccountRepository.class);
    private final AccountingAccountClassificationRepository classifications =
            mock(AccountingAccountClassificationRepository.class);
    private final DreClassificationRepository catalog = mock(DreClassificationRepository.class);
    private final AccountingClassificationImportHistoryService history =
            mock(AccountingClassificationImportHistoryService.class);

    private final GestaoClassificationImportService service =
            new GestaoClassificationImportService(
                    reader, sources, permissions, accounts, classifications, catalog, history);

    private final UUID actorId = UUID.randomUUID();
    private final UUID companyId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final byte[] file = "synthetic-ooxml".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private final Company company = mock(Company.class);
    private final AccountingSource source = mock(AccountingSource.class);
    private final AccountingAccount account = mock(AccountingAccount.class);
    private final UUID accountId = UUID.randomUUID();
    private final String accountKey = "1.1.01.001.001.10";
    private final UUID batchId = UUID.randomUUID();
    private final UUID targetId = UUID.randomUUID();
    private final DreClassification target = mock(DreClassification.class);

    @BeforeEach
    void prepare() {
        when(company.getId()).thenReturn(companyId);
        when(source.getId()).thenReturn(sourceId);
        when(source.getCompany()).thenReturn(company);
        when(source.getType()).thenReturn(AccountingSourceType.QUESTOR);
        when(source.isActive()).thenReturn(true);
        when(sources.findById(sourceId)).thenReturn(Optional.of(source));
        when(permissions.hasFreshPermission(actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);

        when(account.getId()).thenReturn(accountId);
        when(account.getAccountKey()).thenReturn(accountKey);
        when(account.getDescription()).thenReturn("Conta sintética de teste");

        when(reader.read(file)).thenReturn(new GestaoPlanoQWorkbook(List.of(
                new GestaoPlanoQRow(2, accountKey, "RESULTADO", "RECEITAS", "SERVICOS"))));
        when(target.getId()).thenReturn(targetId);
        when(target.getDreClassification()).thenReturn("RESULTADO");
        when(target.getDreOpenClassification()).thenReturn("RECEITAS");
        when(target.getEbitdaClassification()).thenReturn("SERVICOS");
        when(target.isActive()).thenReturn(true);
        when(accounts.findAllByAccountingSourceIdAndAccountKeyIn(eq(sourceId), anyCollection()))
                .thenReturn(List.of(account));
        when(classifications.findAllByAccountingAccountIdIn(anyCollection())).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(List.of(target));
        when(catalog.findAllForUpdate()).thenReturn(List.of(target));
        when(history.recordApplied(
                any(), any(), any(), anyString(), anyInt(), anyInt(), anyCollection()))
                .thenReturn(batchId);
    }

    @Test
    void shouldResolveAccountKeyOnlyInsideSelectedAccountingSource() {
        var preview = service.preview(actorId, companyId, sourceId, file);

        assertThat(preview.readyCount()).isEqualTo(1);
        assertThat(preview.rows()).singleElement()
                .satisfies(row -> {
                    assertThat(row.accountKey()).isEqualTo(accountKey);
                    assertThat(row.status()).isEqualTo(GestaoClassificationImportStatus.READY);
                });
        verify(accounts).findAllByAccountingSourceIdAndAccountKeyIn(
                eq(sourceId), argThat(keys -> keys.size() == 1 && keys.contains(accountKey)));
    }

    @Test
    void shouldClassifyPendingAccountAfterMatchingPreview() {
        var preview = service.preview(actorId, companyId, sourceId, file);

        when(accounts.findAllLockedByAccountingSourceIdAndAccountKeyIn(eq(sourceId), anyCollection()))
                .thenReturn(List.of(account));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection())).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(List.of(target));
        when(catalog.findAllForUpdate()).thenReturn(List.of(target));

        var receipt = service.confirm(
                actorId,
                companyId,
                sourceId,
                preview.fileSha256(),
                preview.previewFingerprint(),
                false,
                file);

        assertThat(receipt.batchId()).isEqualTo(batchId);
        assertThat(receipt.classifiedCount()).isEqualTo(1);
        assertThat(receipt.reclassifiedCount()).isZero();

        var lockOrder = inOrder(catalog, classifications);
        lockOrder.verify(catalog).findAllForUpdate();
        lockOrder.verify(classifications).findAllLockedByAccountingAccountIdIn(anyCollection());

        verify(classifications).saveAllAndFlush(argThat(items ->
                items instanceof java.util.Collection<?> collection && collection.size() == 1));
        verify(history).recordApplied(
                eq(actorId),
                eq(companyId),
                eq(sourceId),
                eq(preview.fileSha256()),
                eq(1),
                eq(0),
                argThat(items -> items.size() == 1
                        && items.iterator().next().action() == AccountingClassificationImportAction.CLASSIFIED
                        && items.iterator().next().previousDreClassificationId() == null
                        && targetId.equals(items.iterator().next().appliedDreClassificationId())
                        && items.iterator().next().appliedClassificationVersion() == 0L));
    }

    @Test
    void shouldRequireExplicitPermissionBeforeReclassifyingExistingAccount() {
        var oldTarget = new DreClassification("RESULTADO", "DESPESAS", "OUTROS");
        var existing = new AccountingAccountClassification(account, oldTarget);

        when(classifications.findAllByAccountingAccountIdIn(anyCollection())).thenReturn(List.of(existing));

        var preview = service.preview(actorId, companyId, sourceId, file);
        assertThat(preview.wouldReclassifyCount()).isEqualTo(1);

        when(accounts.findAllLockedByAccountingSourceIdAndAccountKeyIn(eq(sourceId), anyCollection()))
                .thenReturn(List.of(account));
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection())).thenReturn(List.of(existing));

        assertThatThrownBy(() -> service.confirm(
                actorId,
                companyId,
                sourceId,
                preview.fileSha256(),
                preview.previewFingerprint(),
                false,
                file))
                .isInstanceOfSatisfying(
                        GestaoClassificationImportException.class,
                        error -> assertThat(error.reason()).isEqualTo(
                                GestaoClassificationImportException.Reason.RECLASSIFICATION_CONFIRMATION_REQUIRED));

        verify(classifications, never()).saveAllAndFlush(any());
    }

    @Test
    void shouldInsertMissingGlobalTriplesInDeterministicOrder() {
        var accountZ = mock(AccountingAccount.class);
        var accountA = mock(AccountingAccount.class);
        var idZ = UUID.randomUUID();
        var idA = UUID.randomUUID();
        when(accountZ.getId()).thenReturn(idZ);
        when(accountZ.getAccountKey()).thenReturn("9.9.9.9");
        when(accountZ.getDescription()).thenReturn("Conta Z");
        when(accountA.getId()).thenReturn(idA);
        when(accountA.getAccountKey()).thenReturn("1.1.1.1");
        when(accountA.getDescription()).thenReturn("Conta A");

        when(reader.read(file)).thenReturn(new GestaoPlanoQWorkbook(List.of(
                new GestaoPlanoQRow(2, "9.9.9.9", "Z-RESULTADO", "B", "C"),
                new GestaoPlanoQRow(3, "1.1.1.1", "A-RESULTADO", "B", "C"))));
        when(accounts.findAllByAccountingSourceIdAndAccountKeyIn(eq(sourceId), anyCollection()))
                .thenReturn(List.of(accountZ, accountA));
        when(accounts.findAllLockedByAccountingSourceIdAndAccountKeyIn(eq(sourceId), anyCollection()))
                .thenReturn(List.of(accountZ, accountA));
        when(classifications.findAllByAccountingAccountIdIn(anyCollection())).thenReturn(List.of());
        when(classifications.findAllLockedByAccountingAccountIdIn(anyCollection())).thenReturn(List.of());
        when(catalog.findAll()).thenReturn(List.of());
        when(catalog.findAllForUpdate()).thenReturn(List.of());
        when(catalog.insertIfAbsent(any(), anyString(), anyString(), anyString())).thenReturn(1);
        when(catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    var created = mock(DreClassification.class);
                    when(created.getId()).thenReturn(UUID.randomUUID());
                    when(created.getDreClassification()).thenReturn(invocation.getArgument(0));
                    when(created.getDreOpenClassification()).thenReturn(invocation.getArgument(1));
                    when(created.getEbitdaClassification()).thenReturn(invocation.getArgument(2));
                    return Optional.of(created);
                });

        var preview = service.preview(actorId, companyId, sourceId, file);
        service.confirm(
                actorId,
                companyId,
                sourceId,
                preview.fileSha256(),
                preview.previewFingerprint(),
                false,
                file);

        var order = inOrder(catalog);
        order.verify(catalog).insertIfAbsent(any(), eq("A-RESULTADO"), eq("B"), eq("C"));
        order.verify(catalog).insertIfAbsent(any(), eq("Z-RESULTADO"), eq("B"), eq("C"));
    }

    @Test
    void shouldBlockNewLinkWhenImportedTargetExistsButIsInactive() {
        when(target.isActive()).thenReturn(false);

        var preview = service.preview(actorId, companyId, sourceId, file);

        assertThat(preview.blockingIssueCount()).isEqualTo(1);
        assertThat(preview.readyCount()).isZero();
        assertThat(preview.rows()).singleElement()
                .satisfies(row -> assertThat(row.status())
                        .isEqualTo(GestaoClassificationImportStatus.INACTIVE_CLASSIFICATION));
    }

    @Test
    void shouldKeepAlreadyMatchedHistoricalLinkWhenCatalogEntryIsInactive() {
        when(target.isActive()).thenReturn(false);
        var existing = new AccountingAccountClassification(account, target);
        when(classifications.findAllByAccountingAccountIdIn(anyCollection())).thenReturn(List.of(existing));

        var preview = service.preview(actorId, companyId, sourceId, file);

        assertThat(preview.blockingIssueCount()).isZero();
        assertThat(preview.alreadyMatchedCount()).isEqualTo(1);
        assertThat(preview.rows()).singleElement()
                .satisfies(row -> assertThat(row.status())
                        .isEqualTo(GestaoClassificationImportStatus.ALREADY_MATCHED));
    }

    @Test
    void shouldRejectSourceFromAnotherCompanyEvenWithSameAccountKey() {
        UUID anotherCompanyId = UUID.randomUUID();
        when(company.getId()).thenReturn(anotherCompanyId);

        assertThatThrownBy(() -> service.preview(actorId, companyId, sourceId, file))
                .isInstanceOfSatisfying(
                        GestaoClassificationImportException.class,
                        error -> assertThat(error.reason()).isEqualTo(
                                GestaoClassificationImportException.Reason.SOURCE_NOT_AVAILABLE));

        verifyNoInteractions(accounts, classifications, catalog);
    }
}
