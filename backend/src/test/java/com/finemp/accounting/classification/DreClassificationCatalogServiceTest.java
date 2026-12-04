package com.finemp.accounting.classification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DreClassificationCatalogServiceTest {

    private final DreClassificationRepository catalog = mock(DreClassificationRepository.class);
    private final AccountingAccountClassificationRepository classificationLinks =
            mock(AccountingAccountClassificationRepository.class);
    private final CompanyPermissionAuthorizationService permissions =
            mock(CompanyPermissionAuthorizationService.class);
    private final DreClassificationCatalogService service =
            new DreClassificationCatalogService(catalog, classificationLinks, permissions);

    @Test
    void createsFirstGlobalClassificationWhenActorCanManageCompany() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();
        var request = new DreClassificationCreateRequest(" RESULTADO ", " RECEITAS ", " SERVICOS ");

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);
        when(catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                "RESULTADO", "RECEITAS", "SERVICOS"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new DreClassification("RESULTADO", "RECEITAS", "SERVICOS")));
        when(catalog.insertIfAbsent(any(), eq("RESULTADO"), eq("RECEITAS"), eq("SERVICOS")))
                .thenReturn(1);

        var result = service.createOrGet(actor, company, request);

        assertThat(result.dreClassification()).isEqualTo("RESULTADO");
        assertThat(result.dreOpenClassification()).isEqualTo("RECEITAS");
        assertThat(result.ebitdaClassification()).isEqualTo("SERVICOS");
        verify(catalog).insertIfAbsent(any(), eq("RESULTADO"), eq("RECEITAS"), eq("SERVICOS"));
    }

    @Test
    void reusesExistingTripleWithoutDuplicate() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();
        var existing = new DreClassification("RESULTADO", "RECEITAS", "SERVICOS");

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);
        when(catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                "RESULTADO", "RECEITAS", "SERVICOS"))
                .thenReturn(Optional.of(existing));

        var result = service.createOrGet(actor, company,
                new DreClassificationCreateRequest("RESULTADO", "RECEITAS", "SERVICOS"));

        assertThat(result.dreClassification()).isEqualTo("RESULTADO");
        verify(catalog, never()).insertIfAbsent(any(), anyString(), anyString(), anyString());
    }


    @Test
    void viewerCanListOnlyActiveCatalogEntries() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();
        var active = new DreClassification("EBITDA", "RECEITA BRUTA", "SERVICOS");

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW))
                .thenReturn(true);
        when(catalog.findAllByActiveOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc(true))
                .thenReturn(List.of(active));

        var result = service.list(actor, company, true);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().active()).isTrue();
        verify(catalog).findAllByActiveOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc(true);
    }

    @Test
    void creatingAnExistingInactiveTripleReactivatesItInsteadOfDuplicating() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();
        var existing = new DreClassification("EBITDA", "RECEITA BRUTA", "SERVICOS");
        existing.deactivate();

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);
        when(catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                "EBITDA", "RECEITA BRUTA", "SERVICOS"))
                .thenReturn(Optional.of(existing));

        var result = service.createOrGet(actor, company,
                new DreClassificationCreateRequest("EBITDA", "RECEITA BRUTA", "SERVICOS"));

        assertThat(result.active()).isTrue();
        verify(catalog).flush();
        verify(catalog, never()).insertIfAbsent(any(), anyString(), anyString(), anyString());
    }


    @Test
    void editingCatalogSynchronizesCopiedReportFieldsInExistingLinks() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();
        UUID classificationId = UUID.randomUUID();

        var classification = new DreClassification("RESULTADO", "RECEITAS", "SERVICOS");
        var account = mock(com.finemp.accounting.account.AccountingAccount.class);
        var link = new AccountingAccountClassification(account, classification);

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(true);
        when(catalog.findByIdForUpdate(classificationId)).thenReturn(Optional.of(classification));
        when(catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                "RESULTADO", "RECEITAS OPERACIONAIS", "SERVICOS"))
                .thenReturn(Optional.empty());
        when(classificationLinks.findAllByClassificationId(classificationId)).thenReturn(List.of(link));

        service.update(actor, company, classificationId,
                new DreClassificationUpdateRequest(
                        "RESULTADO", "RECEITAS OPERACIONAIS", "SERVICOS", 0L));

        assertThat(link.getDreOpenClassification()).isEqualTo("RECEITAS OPERACIONAIS");
        verify(classificationLinks).flush();
    }

    @Test
    void failsClosedWhenPermissionWasRevoked() {
        UUID actor = UUID.randomUUID();
        UUID company = UUID.randomUUID();

        when(permissions.hasFreshPermission(actor, company, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))
                .thenReturn(false);

        assertThatThrownBy(() -> service.createOrGet(actor, company,
                new DreClassificationCreateRequest("RESULTADO", "RECEITAS", "SERVICOS")))
                .isInstanceOf(OrganizationAccessDeniedException.class);

        verifyNoInteractions(catalog);
    }
}
