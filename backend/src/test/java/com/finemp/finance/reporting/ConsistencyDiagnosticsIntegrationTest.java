package com.finemp.finance.reporting;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.billing.*;
import com.finemp.company.*;
import com.finemp.contracts.*;
import com.finemp.finance.partner.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.debt.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ConsistencyDiagnosticsIntegrationTest {

    private long categorySequence = 1;

    @Autowired ConsistencyDiagnosticsService diagnostics;
    @Autowired CompanyRepository companies;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired BusinessPartnerRepository partners;
    @Autowired ContractRepository contracts;
    @Autowired ServiceInvoiceRepository invoices;
    @Autowired DebtAgreementRepository debts;
    @Autowired DebtInstallmentEntryLinkService debtLinks;
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired FinancialEntryRepository entries;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    @Test
    void consistentLinksReturnZeroIssuesAndExplicitPartialCoverage() {
        var fixture = fixture();

        var report = diagnostics.report(
                fixture.allowed().getId(),
                fixture.owner().getId());

        assertThat(report.partial()).isTrue();
        assertThat(report.coverage())
                .containsExactly(
                        "CONTRACTS",
                        "SERVICE_INVOICES",
                        "REFERENTIAL_LINKS");
        assertThat(report.issueCount()).isZero();
        assertThat(report.checks())
                .allSatisfy(check -> {
                    assertThat(check.status()).isEqualTo("OK");
                    assertThat(check.occurrenceCount()).isZero();
                    assertThat(check.occurrenceIds()).isEmpty();
                });
    }

    @Test
    void detectsOnlyCompanyScopedReferentialInconsistenciesAndReturnsTechnicalIds() {
        var fixture = fixture();

        var crossPartnerContract = contract(
                fixture.owner(),
                fixture.ownerPartner(),
                "Owner cross-partner contract");
        jdbc.update(
                "UPDATE contracts SET business_partner_id=? WHERE id=?",
                fixture.foreignPartner().getId(),
                crossPartnerContract.getId());

        var foreignPartnerInvoice = invoice(
                fixture.owner(),
                fixture.ownerPartner(),
                null,
                "Owner invoice foreign partner");
        jdbc.update(
                "UPDATE service_invoice_drafts SET business_partner_id=? WHERE id=?",
                fixture.foreignPartner().getId(),
                foreignPartnerInvoice.getId());

        var mismatchContract = contract(
                fixture.owner(),
                fixture.ownerPartner(),
                "Owner mismatch contract");
        var mismatchInvoice = invoice(
                fixture.owner(),
                fixture.ownerPartner(),
                mismatchContract,
                "Owner invoice mismatched partner");
        jdbc.update(
                "UPDATE service_invoice_drafts SET business_partner_id=? WHERE id=?",
                fixture.foreignPartner().getId(),
                mismatchInvoice.getId());

        var foreignContract = contract(
                fixture.other(),
                fixture.foreignPartner(),
                "Foreign company contract");
        jdbc.update(
                "UPDATE contracts SET business_partner_id=? WHERE id=?",
                fixture.ownerPartner().getId(),
                foreignContract.getId());
        var crossContractInvoice = invoice(
                fixture.owner(),
                fixture.ownerPartner(),
                null,
                "Owner invoice foreign contract");
        jdbc.update(
                "UPDATE service_invoice_drafts SET contract_id=? WHERE id=?",
                foreignContract.getId(),
                crossContractInvoice.getId());

        var foreignOnly = contract(
                fixture.other(),
                fixture.foreignPartner(),
                "Foreign-only inconsistent contract");
        jdbc.update(
                "UPDATE contracts SET business_partner_id=? WHERE id=?",
                fixture.ownerPartner().getId(),
                foreignOnly.getId());

        var report = diagnostics.report(
                fixture.allowed().getId(),
                fixture.owner().getId());

        assertThat(report.issueCount()).isEqualTo(5);
        assertCheck(
                report,
                "CONTRACT_PARTNER_COMPANY",
                crossPartnerContract.getId());
        assertCheck(
                report,
                "SERVICE_INVOICE_PARTNER_COMPANY",
                foreignPartnerInvoice.getId(),
                mismatchInvoice.getId());
        assertCheck(
                report,
                "SERVICE_INVOICE_CONTRACT_COMPANY",
                crossContractInvoice.getId());
        assertCheck(
                report,
                "SERVICE_INVOICE_CONTRACT_PARTNER",
                mismatchInvoice.getId());

        assertThat(report.checks().stream()
                .flatMap(check -> check.occurrenceIds().stream()))
                .doesNotContain(foreignOnly.getId());
    }

    @Test
    void debtCoverageIsOptionalAndDetectsCrossCompanyInstallmentLinks() {
        var fixture = fixture();

        var debtReader = user("debt-reader");
        grant(
                debtReader,
                fixture.owner(),
                Set.of(
                        CompanyPermission.CONTRACT_VIEW,
                        CompanyPermission.BILLING_VIEW,
                        CompanyPermission.DEBT_MANAGE,
                        CompanyPermission.FINANCIAL_ENTRY_MANAGE));

        UUID bank = banks.saveAndFlush(new BankAccount(
                fixture.owner(),
                "Synthetic diagnostics bank",
                BankAccountType.CURRENT,
                new BigDecimal("0.00"),
                LocalDate.of(2026, 1, 1),
                true)).getId();
        UUID expenseCategory = expenseCategory(fixture.owner());

        var ownerDebt = debt(fixture.owner(), "Owner debt");
        var foreignDebt = debt(fixture.other(), "Foreign debt");
        UUID entryId = expenseEntry(
                fixture.owner(),
                debtReader,
                bank,
                expenseCategory);

        debtLinks.link(
                debtReader.getId(),
                fixture.owner().getId(),
                ownerDebt.getId(),
                1,
                entryId,
                DebtInstallmentComponent.PRINCIPAL);

        UUID linkId = jdbc.queryForObject(
                "SELECT id FROM debt_installment_entry_links WHERE financial_entry_id=?",
                UUID.class,
                entryId);
        UUID foreignInstallment = foreignDebt.getInstallments().getFirst().getId();

        // Estado impossível pelos comandos atuais, mas possível em legado sem FK composta
        // entre link.company_id e a Company do acordo da parcela.
        jdbc.update(
                "UPDATE debt_installment_entry_links SET debt_installment_id=? WHERE id=?",
                foreignInstallment,
                linkId);

        var debtReport = diagnostics.report(
                debtReader.getId(),
                fixture.owner().getId());

        assertThat(debtReport.coverage())
                .containsExactly(
                        "CONTRACTS",
                        "SERVICE_INVOICES",
                        "REFERENTIAL_LINKS",
                        "DEBT_INSTALLMENT_LINKS");
        assertCheck(
                debtReport,
                "DEBT_INSTALLMENT_LINK_COMPANY",
                linkId);

        // A capability nova não torna DEBT obrigatório para a cobertura antiga.
        var originalReport = diagnostics.report(
                fixture.allowed().getId(),
                fixture.owner().getId());
        assertThat(originalReport.coverage())
                .containsExactly(
                        "CONTRACTS",
                        "SERVICE_INVOICES",
                        "REFERENTIAL_LINKS");
        assertThat(originalReport.checks())
                .noneMatch(check -> check.code().startsWith("DEBT_"));
    }

    @Test
    void httpExecutesOnlyTheCapabilityFamiliesTheActorCanRead() throws Exception {
        var fixture = fixture();

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/diagnostics",
                        fixture.owner().getId())
                        .with(authentication(auth(fixture.allowed()))))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Cache-Control",
                        containsString("no-store")))
                .andExpect(jsonPath("$.partial").value(true))
                .andExpect(jsonPath("$.issueCount").value(0))
                .andExpect(jsonPath("$.coverage").value(
                        contains("CONTRACTS", "SERVICE_INVOICES", "REFERENTIAL_LINKS")))
                .andExpect(content().string(not(containsString(
                        fixture.ownerPartner().getProfile().name()))))
                .andExpect(content().string(not(containsString(
                        fixture.ownerPartner().getProfile().document()))));

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/diagnostics",
                        fixture.owner().getId())
                        .with(authentication(auth(fixture.contractOnly()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage").value(contains("CONTRACTS")))
                .andExpect(jsonPath("$.checks.length()").value(1))
                .andExpect(jsonPath("$.checks[0].code").value("CONTRACT_PARTNER_COMPANY"));

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/diagnostics",
                        fixture.owner().getId())
                        .with(authentication(auth(fixture.billingOnly()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage").value(contains("SERVICE_INVOICES")))
                .andExpect(jsonPath("$.checks.length()").value(1))
                .andExpect(jsonPath("$.checks[0].code").value("SERVICE_INVOICE_PARTNER_COMPANY"));

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/diagnostics",
                        fixture.other().getId())
                        .with(authentication(auth(fixture.allowed()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code")
                        .value("CONSISTENCY_DIAGNOSTICS_ACCESS_DENIED"));
    }

    @Test
    void inventoryOnlyCoverageDetectsNegativeStockWithoutRequiringContractsOrBilling() {
        var owner = companies.saveAndFlush(
                new Company("Synthetic inventory diagnostics", "73737373000173"));
        var inventoryReader = user("inventory-reader");
        grant(
                inventoryReader,
                owner,
                Set.of(CompanyPermission.INVENTORY_VIEW));

        UUID negative = inventoryProduct(owner, "Negative");
        inventoryAdjustment(owner, negative, "2026-01-01", "INBOUND", "1.000", "10.0000");
        inventoryAdjustment(owner, negative, "2026-01-02", "OUTBOUND", "-2.000", null);

        UUID zero = inventoryProduct(owner, "Zero");
        inventoryAdjustment(owner, zero, "2026-01-01", "INBOUND", "1.000", "10.0000");
        inventoryAdjustment(owner, zero, "2026-01-02", "OUTBOUND", "-1.000", null);

        var report = diagnostics.report(inventoryReader.getId(), owner.getId());

        assertThat(report.coverage()).containsExactly("INVENTORY_MANUAL_ADJUSTMENTS");
        assertThat(report.issueCount()).isEqualTo(1);
        assertCheck(report, "INVENTORY_NEGATIVE_STOCK", negative);
    }

    private UUID inventoryProduct(Company company, String description) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO inventory_products (
                    id, company_id, sku, description, unit, sale_price,
                    minimum_quantity, active, version, created_at, updated_at
                ) VALUES (?, ?, NULL, ?, 'UN', 0.00, 0.000, TRUE, 0, now(), now())
                """,
                id,
                company.getId(),
                description);
        return id;
    }

    private void inventoryAdjustment(
            Company company,
            UUID productId,
            String date,
            String type,
            String quantity,
            String unitCost) {
        jdbc.update("""
                INSERT INTO inventory_adjustments (
                    id, company_id, product_id, adjustment_date, type,
                    quantity_delta, unit_cost, reason, version, created_at, updated_at
                ) VALUES (?, ?, ?, ?::date, ?, ?::numeric, ?::numeric,
                          'Synthetic diagnostics inventory', 0, now(), now())
                """,
                UUID.randomUUID(),
                company.getId(),
                productId,
                date,
                type,
                quantity,
                unitCost);
    }

    private Fixture fixture() {
        var owner = companies.saveAndFlush(
                new Company("Synthetic diagnostics owner", "71717171000171"));
        var other = companies.saveAndFlush(
                new Company("Synthetic diagnostics other", "72727272000172"));

        var allowed = user("allowed");
        var contractOnly = user("contract-only");
        var billingOnly = user("billing-only");

        grant(
                allowed,
                owner,
                Set.of(
                        CompanyPermission.CONTRACT_VIEW,
                        CompanyPermission.BILLING_VIEW));
        grant(
                contractOnly,
                owner,
                Set.of(CompanyPermission.CONTRACT_VIEW));
        grant(
                billingOnly,
                owner,
                Set.of(CompanyPermission.BILLING_VIEW));

        var ownerPartner = partner(
                owner,
                "12ABC34501DE35");
        var foreignPartner = partner(
                other,
                "98ZYX76543WV39");

        var ownerContract = contract(
                owner,
                ownerPartner,
                "Consistent owner contract");
        invoice(
                owner,
                ownerPartner,
                ownerContract,
                "Consistent owner invoice");

        return new Fixture(
                owner,
                other,
                allowed,
                contractOnly,
                billingOnly,
                ownerPartner,
                foreignPartner);
    }

    private DebtAgreement debt(Company company, String description) {
        return debts.saveAndFlush(new DebtAgreement(
                company,
                null,
                new DebtAgreementValues(
                        DebtOrigin.TAX,
                        description,
                        DebtAmortizationSystem.SAC,
                        new BigDecimal("100.00"),
                        1,
                        BigDecimal.ZERO,
                        DebtRateInputPeriod.MONTHLY,
                        null,
                        LocalDate.of(2026, 2, 1))));
    }

    private UUID expenseCategory(Company company) {
        var group = FinancialCategory.group(
                company,
                FinancialDirection.EXPENSE,
                categorySequence++,
                "Synthetic diagnostics expense");
        group.updateGroup(
                "Synthetic diagnostics expense",
                CashActivity.FINANCING,
                OperationalDreLine.DFIN,
                null);
        group = categories.saveAndFlush(group);
        return categories.saveAndFlush(
                FinancialCategory.subcategory(
                        group,
                        1,
                        "Synthetic diagnostics expense child")).getId();
    }

    private UUID expenseEntry(
            Company company,
            UserAccount actor,
            UUID bank,
            UUID category) {
        var date = LocalDate.of(2026, 2, 1);
        var values = new FinancialEntryValues(
                FinancialDirection.EXPENSE,
                "Synthetic diagnostics debt payment",
                new BigDecimal("100.00"),
                date,
                date,
                YearMonth.from(date),
                date,
                null,
                null,
                bank,
                category,
                null,
                null,
                null,
                "",
                "SYNTHETIC",
                "");
        return entries.saveAndFlush(
                new FinancialEntry(company, values, actor.getId())).getId();
    }

    private UserAccount user(String suffix) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic diagnostics " + suffix,
                UUID.randomUUID() + "@example.invalid",
                "hash"));
    }

    private void grant(
            UserAccount user,
            Company company,
            Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(
                user,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                permissions));
    }

    private BusinessPartner partner(
            Company company,
            String document) {
        return partners.saveAndFlush(new BusinessPartner(
                company,
                new BusinessPartnerProfile(
                        PartnerPersonType.LEGAL_ENTITY,
                        document,
                        "Synthetic Diagnostics Partner",
                        "Synthetic Diagnostics",
                        PartnerRole.BOTH,
                        "",
                        "",
                        "",
                        "São Paulo",
                        "SP",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "3550308",
                        "",
                        "",
                        "",
                        true)));
    }

    private Contract contract(
            Company company,
            BusinessPartner partner,
            String description) {
        return contracts.saveAndFlush(new Contract(
                company,
                partner,
                new ContractValues(
                        ContractDirection.INCOME,
                        description,
                        LocalDate.of(2026, 1, 1),
                        null,
                        10,
                        new BigDecimal("100.00"),
                        true)));
    }

    private ServiceInvoiceDraft invoice(
            Company company,
            BusinessPartner partner,
            Contract contract,
            String serviceText) {
        return invoices.saveAndFlush(new ServiceInvoiceDraft(
                company,
                partner,
                contract,
                new ServiceInvoiceDraftValues(
                        LocalDate.of(2026, 11, 1),
                        serviceText,
                        new BigDecimal("100.00"),
                        BigDecimal.ZERO,
                        false,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO)));
    }

    private static UsernamePasswordAuthenticationToken auth(
            UserAccount user) {
        return new UsernamePasswordAuthenticationToken(
                new UserAccountPrincipal(user),
                null,
                List.of());
    }

    private static void assertCheck(
            ConsistencyDiagnosticsService.Report report,
            String code,
            UUID... ids) {
        var check = report.checks().stream()
                .filter(candidate -> candidate.code().equals(code))
                .findFirst()
                .orElseThrow();

        assertThat(check.status()).isEqualTo("ISSUE");
        assertThat(check.occurrenceCount()).isEqualTo(ids.length);
        assertThat(check.occurrenceIds())
                .containsExactlyInAnyOrder(ids);
    }

    private record Fixture(
            Company owner,
            Company other,
            UserAccount allowed,
            UserAccount contractOnly,
            UserAccount billingOnly,
            BusinessPartner ownerPartner,
            BusinessPartner foreignPartner) {
    }
}
