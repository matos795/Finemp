package com.finemp.contracts;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.partner.BusinessPartner;
import com.finemp.finance.partner.BusinessPartnerProfile;
import com.finemp.finance.partner.BusinessPartnerRepository;
import com.finemp.finance.partner.PartnerPersonType;
import com.finemp.finance.partner.PartnerRole;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.springframework.beans.factory.ObjectProvider;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ContractServiceTest {

    @Mock ContractRepository contracts;
    @Mock CompanyRepository companies;
    @Mock BusinessPartnerRepository partners;
    @Mock CompanyPermissionAuthorizationService permissions;
    @Mock ObjectProvider<ContractPartnerChangeGuard> partnerChangeGuards;

    @Test
    void managePermissionIsRequiredForCreate() {
        var actor = UUID.randomUUID();
        var companyId = UUID.randomUUID();
        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE))
                .thenReturn(false);

        var service = service();

        assertThrows(
                OrganizationAccessDeniedException.class,
                () -> service.create(actor, companyId, request(UUID.randomUUID(), null)));

        verifyNoInteractions(companies, partners, contracts);
    }

    @Test
    void contractManagerCanUseTheNarrowPartnerLookupWithoutPartnerPermissions() {
        var actor = UUID.randomUUID();
        var companyId = UUID.randomUUID();

        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE))
                .thenReturn(true);
        when(partners.searchActiveLookup(eq(companyId), eq("cliente"), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());

        var result = service().listPartnerOptions(actor, companyId, " cliente ", 0, 50);

        assertTrue(result.items().isEmpty());
        verify(partners).searchActiveLookup(eq(companyId), eq("cliente"), any());
        verify(permissions, never()).hasFreshPermission(
                actor,
                companyId,
                CompanyPermission.BUSINESS_PARTNER_VIEW);
        verify(permissions, never()).hasFreshPermission(
                actor,
                companyId,
                CompanyPermission.BUSINESS_PARTNER_MANAGE);
    }

    @Test
    void partnerMustBelongToSameCompany() {
        var actor = UUID.randomUUID();
        var companyId = UUID.randomUUID();
        var partnerId = UUID.randomUUID();
        var company = new Company("Empresa", "12345678000195");

        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE))
                .thenReturn(true);
        when(companies.findLockedById(companyId)).thenReturn(Optional.of(company));
        when(partners.findByIdAndCompanyId(partnerId, companyId)).thenReturn(Optional.empty());

        var service = service();

        assertThrows(
                RuntimeException.class,
                () -> service.create(actor, companyId, request(partnerId, null)));

        verify(contracts, never()).saveAndFlush(any());
    }

    @Test
    void staleVersionBlocksUpdateBeforeMutation() {
        var actor = UUID.randomUUID();
        var companyId = UUID.randomUUID();
        var contractId = UUID.randomUUID();
        var partnerId = UUID.randomUUID();
        var company = mock(Company.class);
        var contract = mock(Contract.class);

        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE))
                .thenReturn(true);
        when(companies.findLockedById(companyId)).thenReturn(Optional.of(company));
        when(contracts.findByIdAndCompanyId(contractId, companyId)).thenReturn(Optional.of(contract));
        when(contract.getVersion()).thenReturn(0L);

        var service = service();

        assertThrows(
                ContractConflictException.class,
                () -> service.update(actor, companyId, contractId, request(partnerId, 1L)));

        verify(partners, never()).findByIdAndCompanyId(any(), any());
        verify(contract, never()).replace(any(), any());
    }

    @Test
    void referencedContractCannotChangeBusinessPartner() {
        var actor = UUID.randomUUID();
        var companyId = UUID.randomUUID();
        var contractId = UUID.randomUUID();
        var currentPartnerId = UUID.randomUUID();
        var requestedPartnerId = UUID.randomUUID();
        var company = mock(Company.class);
        var contract = mock(Contract.class);
        var currentPartner = mock(BusinessPartner.class);
        var requestedPartner = mock(BusinessPartner.class);
        var guard = mock(ContractPartnerChangeGuard.class);

        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE))
                .thenReturn(true);
        when(companies.findLockedById(companyId)).thenReturn(Optional.of(company));
        when(contracts.findByIdAndCompanyId(contractId, companyId)).thenReturn(Optional.of(contract));
        when(contract.getVersion()).thenReturn(0L);
        when(contract.getBusinessPartner()).thenReturn(currentPartner);
        when(currentPartner.getId()).thenReturn(currentPartnerId);
        when(partners.findByIdAndCompanyId(requestedPartnerId, companyId))
                .thenReturn(Optional.of(requestedPartner));
        when(requestedPartner.getId()).thenReturn(requestedPartnerId);
        when(partnerChangeGuards.orderedStream()).thenReturn(java.util.stream.Stream.of(guard));
        when(guard.blocksPartnerChange(companyId, contractId)).thenReturn(true);

        var error = assertThrows(
                ContractConflictException.class,
                () -> service().update(
                        actor,
                        companyId,
                        contractId,
                        request(requestedPartnerId, 0L)));

        assertEquals(
                ContractConflictException.Reason.REFERENCED_PARTNER_CHANGE,
                error.reason());
        verify(contract, never()).replace(any(), any());
    }

    @Test
    void moneyRejectsFractionsOfCent() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ContractValues(
                        ContractDirection.INCOME,
                        "Mensalidade",
                        LocalDate.of(2026, 1, 1),
                        null,
                        10,
                        new java.math.BigDecimal("10.001"),
                        true));
    }

    private ContractService service() {
        return new ContractService(
                contracts,
                companies,
                partners,
                permissions,
                partnerChangeGuards,
                mock(ContractAdjustmentRepository.class));
    }

    private ContractRequest request(UUID partnerId, Long version) {
        return new ContractRequest(
                partnerId,
                ContractDirection.INCOME,
                "Mensalidade",
                LocalDate.of(2026, 1, 1),
                null,
                10,
                "100.00",
                true,
                version,
                null,
                null);
    }
}
