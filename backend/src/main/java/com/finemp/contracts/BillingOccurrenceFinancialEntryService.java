package com.finemp.contracts;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.entry.*;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(
        prefix = "finemp.finance.entries",
        name = {"enabled", "commands.enabled"},
        havingValue = "true")
@Transactional(readOnly = true)
public class BillingOccurrenceFinancialEntryService {

    private final BillingOccurrenceRepository occurrences;
    private final BillingOccurrenceEntryLinkRepository links;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final FinancialEntryCommandService financialEntries;
    private final Clock clock;

    public BillingOccurrenceFinancialEntryService(
            BillingOccurrenceRepository occurrences,
            BillingOccurrenceEntryLinkRepository links,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            FinancialEntryCommandService financialEntries,
            Clock clock) {
        this.occurrences = occurrences;
        this.links = links;
        this.companies = companies;
        this.permissions = permissions;
        this.financialEntries = financialEntries;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BillingOccurrenceFinancialEntryResponse create(
            UUID actor,
            UUID companyId,
            UUID occurrenceId,
            UUID commandId,
            BillingOccurrenceFinancialEntryRequest request) {

        requirePermissions(actor, companyId);
        if (occurrenceId == null || commandId == null || request == null
                || request.documentDate() == null
                || request.entryDate() == null
                || request.bankAccountId() == null
                || request.categoryId() == null) {
            throw invalid();
        }

        Company company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requirePermissions(actor, companyId);

        var existing = links.findByOccurrence(companyId, occurrenceId);
        if (existing.isPresent()) {
            return existing(existing.get());
        }

        BillingOccurrence occurrence = occurrences.findDetailedByIdAndCompanyId(
                        occurrenceId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Cobrança gerada"));

        var data = new FinancialEntryCommandData(
                FinancialDirection.valueOf(occurrence.getDirection().name()),
                occurrence.getDescription(),
                occurrence.getAmount(),
                request.documentDate(),
                request.entryDate(),
                YearMonth.from(occurrence.getCompetence()),
                occurrence.getDueDate(),
                null,
                request.bankAccountId(),
                request.categoryId(),
                occurrence.getContract().getBusinessPartner().getId(),
                request.resultCenterId(),
                null,
                request.paymentMethod(),
                request.documentNumber(),
                request.notes());

        var receipt = financialEntries.create(actor, companyId, commandId, data);
        links.saveAndFlush(new BillingOccurrenceEntryLink(
                company,
                occurrence,
                receipt.entryId(),
                actor,
                Instant.now(clock)));

        return new BillingOccurrenceFinancialEntryResponse(
                occurrenceId,
                receipt.entryId());
    }

    private BillingOccurrenceFinancialEntryResponse existing(BillingOccurrenceEntryLink link) {
        return new BillingOccurrenceFinancialEntryResponse(
                link.getOccurrence().getId(),
                link.getFinancialEntryId());
    }

    private void requirePermissions(UUID actor, UUID companyId) {
        if (actor == null || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE)
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Lançamento da cobrança inválido.");
    }
}
