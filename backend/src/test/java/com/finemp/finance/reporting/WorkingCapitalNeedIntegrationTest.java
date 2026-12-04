package com.finemp.finance.reporting;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accountingfirm.*;
import com.finemp.client.*;
import com.finemp.company.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** #732 — Capital de giro (NCG/Fleuriet) sobre PostgreSQL real: classificação herdada, caixa, isolamento e permissões. */
@SpringBootTest(properties = {
        "finemp.finance.catalog.enabled=true",
        "finemp.finance.entries.enabled=true"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WorkingCapitalNeedIntegrationTest {
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired FinancialEntryRepository entries;
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    Company owner, other;
    UserAccount reader, entryOnly, bankOnly;
    UUID ownerBank, ownerSales;
    final List<UUID> firmIds = new ArrayList<>(), clientIds = new ArrayList<>(), userIds = new ArrayList<>();
    long sequence = 1;

    @BeforeEach
    void prepare() {
        owner = company("Owner", "12ABC34501DE35");
        other = company("Other", "98ZYX76543WV39");
        reader = account("Reader");
        entryOnly = account("EntryOnly");
        bankOnly = account("BankOnly");
        grant(reader, owner, Set.of(CompanyPermission.FINANCIAL_ENTRY_VIEW, CompanyPermission.BANK_ACCOUNT_VIEW));
        grant(entryOnly, owner, Set.of(CompanyPermission.FINANCIAL_ENTRY_MANAGE));
        grant(bankOnly, owner, Set.of(CompanyPermission.BANK_ACCOUNT_MANAGE));

        ownerBank = bank(owner, "1000.00");
        ownerSales = category(owner, FinancialDirection.INCOME, CashActivity.OPERATING, OperationalDreLine.REC);
        var bank = ownerBank;
        var sales = ownerSales;
        var costs = category(owner, FinancialDirection.EXPENSE, CashActivity.OPERATING, OperationalDreLine.CUS);
        var admin = category(owner, FinancialDirection.EXPENSE, CashActivity.OPERATING, OperationalDreLine.DADM);
        var payroll = category(owner, FinancialDirection.EXPENSE, CashActivity.OPERATING, OperationalDreLine.DPES);
        var loans = category(owner, FinancialDirection.EXPENSE, CashActivity.FINANCING, OperationalDreLine.DFIN);
        var capex = category(owner, FinancialDirection.EXPENSE, CashActivity.INVESTING, OperationalDreLine.DADM);

        entry(owner, bank, sales, "3000.00", "2026-03-10", "2026-04-09", null, null);
        entry(owner, bank, sales, "1500.00", "2026-03-05", "2026-03-15", "2026-03-25", "1500.00");
        entry(owner, bank, sales, "400.00", "2026-03-20", "2026-03-28", "2026-04-02", "400.00");
        entry(owner, bank, costs, "1200.00", "2026-03-11", "2026-04-10", null, null);
        entry(owner, bank, admin, "300.00", "2026-03-04", "2026-03-14", "2026-03-14", "310.00");
        entry(owner, bank, payroll, "800.00", "2026-03-15", "2026-04-05", null, null);
        entry(owner, bank, loans, "2000.00", "2026-01-01", "2026-12-31", null, null);
        entry(owner, bank, capex, "9000.00", "2026-03-15", "2026-04-15", null, null);
        jdbc.update("INSERT INTO financial_working_capital_settings(company_id,inventory_days,informed_inventory_amount,version) VALUES(?,20,NULL,0)", owner.getId());

        // outra Company com valores que não podem vazar
        var foreignBank = bank(other, "777777.00");
        var foreignSales = category(other, FinancialDirection.INCOME, CashActivity.OPERATING, OperationalDreLine.REC);
        entry(other, foreignBank, foreignSales, "55555.00", "2026-03-10", "2026-04-09", null, null);
    }

    @AfterEach
    void clean() {
        for (var company : List.of(owner, other)) {
            jdbc.update("DELETE FROM debt_agreements WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM financial_working_capital_settings WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM financial_entries WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM financial_categories WHERE company_id=? AND parent_id IS NOT NULL", company.getId());
            jdbc.update("DELETE FROM financial_categories WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM financial_bank_accounts WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)", company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM companies WHERE id=?", company.getId());
        }
        for (var id : clientIds) jdbc.update("DELETE FROM clients WHERE id=?", id);
        for (var id : firmIds) jdbc.update("DELETE FROM accounting_firms WHERE id=?", id);
        for (var id : userIds) jdbc.update("DELETE FROM user_accounts WHERE id=?", id);
    }

    @Test
    void reportReproducesTheReferenceWithInheritedClassificationAndExactMoney() throws Exception {
        mvc.perform(get(route(owner)).param("asOf", "2026-03-31").param("baseMonths", "1").with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.windowFrom").value("2026-03-02"))
                .andExpect(jsonPath("$.cash").value("2190.00"))
                .andExpect(jsonPath("$.receivables").value("3400.00"))
                .andExpect(jsonPath("$.overdueReceivables").value("400.00"))
                .andExpect(jsonPath("$.inventory").value("1000.00"))
                .andExpect(jsonPath("$.inventorySource").value("ESTIMATED"))
                .andExpect(jsonPath("$.operatingAssets").value("4400.00"))
                .andExpect(jsonPath("$.suppliers").value("1200.00"))
                .andExpect(jsonPath("$.payroll").value("800.00"))
                .andExpect(jsonPath("$.operatingLiabilities").value("2000.00"))
                .andExpect(jsonPath("$.workingCapitalNeed").value("2400.00"))
                .andExpect(jsonPath("$.shortTermFinancing").value("2000.00"))
                .andExpect(jsonPath("$.treasuryBalance").value("190.00"))
                .andExpect(jsonPath("$.permanentWorkingCapital").value("2590.00"))
                .andExpect(jsonPath("$.fleurietType").value(2))
                .andExpect(jsonPath("$.dailySales").value("163.33"))
                .andExpect(jsonPath("$.dailyPurchases").value("50.00"))
                .andExpect(jsonPath("$.receivablesDays").value("20.00"))
                .andExpect(jsonPath("$.payablesDays").value("10.00"))
                .andExpect(jsonPath("$.inventoryDays").value(20))
                .andExpect(jsonPath("$.financialCycleDays").value("30.00"))
                .andExpect(jsonPath("$.cycleWorkingCapital").value("3766.67"))
                .andExpect(jsonPath("$.salesDays").value("14.69"))
                .andExpect(jsonPath("$.annualRevenuePercent").value("4.1"))
                .andExpect(jsonPath("$.levers[0].receivables").value("816.67"));
    }

    @Test
    void cycleUsesHomologatedClassificationsAndPaymentsInsideTheWindow() throws Exception {
        // Documento anterior à janela, mas recebido dentro dela. O peso real usa 100,00 efetivos, não 1.000,00 nominais.
        entry(owner, ownerBank, ownerSales, "1000.00", "2026-02-01", "2026-03-03", "2026-03-01", "100.00");

        mvc.perform(get("/api/companies/{companyId}/financial-reports/working-capital-cycle", owner.getId())
                        .param("from", "2026-03-01")
                        .param("to", "2026-03-31")
                        .with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodDays").value(31))
                .andExpect(jsonPath("$.receivableTitles").value(3))
                .andExpect(jsonPath("$.payableTitles").value(2))
                .andExpect(jsonPath("$.receivedTitles").value(2))
                .andExpect(jsonPath("$.paidTitles").value(1))
                .andExpect(jsonPath("$.receivablesGrantedDays").value("22.08"))
                .andExpect(jsonPath("$.receivablesRealDays").value("20.50"))
                .andExpect(jsonPath("$.payablesGrantedDays").value("26.00"))
                .andExpect(jsonPath("$.payablesRealDays").value("10.00"))
                .andExpect(jsonPath("$.receivablesDays").value("20.50"))
                .andExpect(jsonPath("$.payablesDays").value("10.00"))
                .andExpect(jsonPath("$.inventoryDays").value("20.00"))
                .andExpect(jsonPath("$.financialCycleDays").value("30.50"))
                .andExpect(jsonPath("$.dailyRevenue").value("158.06"))
                .andExpect(jsonPath("$.dailyPurchases").value("48.39"))
                .andExpect(jsonPath("$.cycleWorkingCapital").value("4820.97"))
                .andExpect(jsonPath("$.receivablesAnalytics.averageDelayDays").value("9.38"))
                .andExpect(jsonPath("$.receivablesAnalytics.onTimePercent").value("6.2500"))
                .andExpect(jsonPath("$.receivablesAnalytics.discountAmount").value("900.00"))
                .andExpect(jsonPath("$.receivablesAnalytics.openAmount").value("3400.00"))
                .andExpect(jsonPath("$.receivablesAnalytics.overdueAmount").value("400.00"))
                .andExpect(jsonPath("$.receivablesAnalytics.overduePercent").value("11.7647"))
                .andExpect(jsonPath("$.receivablesAnalytics.openDelayDays").value("3.00"))
                .andExpect(jsonPath("$.payablesAnalytics.onTimePercent").value("100.0000"))
                .andExpect(jsonPath("$.payablesAnalytics.interestAmount").value("10.00"))
                .andExpect(jsonPath("$.receivableBands[1].label").value("1 a 30"))
                .andExpect(jsonPath("$.receivableBands[1].titles").value(3))
                .andExpect(jsonPath("$.receivableBands[1].amount").value("4900.00"))
                .andExpect(jsonPath("$.payableBands[1].titles").value(2))
                .andExpect(jsonPath("$.receivablePartners[0].partnerId").value(nullValue()))
                .andExpect(jsonPath("$.receivablePartners[0].volume").value("4900.00"))
                .andExpect(jsonPath("$.receivablePartners[0].overdueOpen").value("400.00"));

        // O mesmo usuário não recebe acesso à outra Company por existir um relatório read-only.
        mvc.perform(get("/api/companies/{companyId}/financial-reports/working-capital-cycle", other.getId())
                        .param("from", "2026-03-01")
                        .param("to", "2026-03-31")
                        .with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isForbidden());
    }

    @Test
    void cycleEvolutionClosesEachMonthAtItsOwnHistoricalPosition() throws Exception {
        entry(owner, ownerBank, ownerSales, "100.00", "2026-01-10", "2026-01-20", "2026-03-05", "100.00");

        mvc.perform(get("/api/companies/{companyId}/financial-reports/working-capital-cycle/evolution", owner.getId())
                        .param("fromMonth", "2026-01")
                        .param("toMonth", "2026-03")
                        .with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.fromMonth").value("2026-01"))
                .andExpect(jsonPath("$.toMonth").value("2026-03"))
                .andExpect(jsonPath("$.points.length()").value(3))
                .andExpect(jsonPath("$.points[0].month").value("2026-01"))
                .andExpect(jsonPath("$.points[0].asOf").value("2026-01-31"))
                .andExpect(jsonPath("$.points[0].receivablesOpenAmount").value("100.00"))
                .andExpect(jsonPath("$.points[0].receivablesOverdueAmount").value("100.00"))
                .andExpect(jsonPath("$.points[0].inventoryDays").value("20.00"))
                .andExpect(jsonPath("$.points[1].asOf").value("2026-02-28"))
                .andExpect(jsonPath("$.points[1].receivablesOpenAmount").value("100.00"))
                .andExpect(jsonPath("$.points[2].asOf").value("2026-03-31"))
                .andExpect(jsonPath("$.points[2].receivablesOpenAmount").value("3400.00"))
                .andExpect(jsonPath("$.points[2].receivablesOverdueAmount").value("400.00"));

        mvc.perform(get("/api/companies/{companyId}/financial-reports/working-capital-cycle/evolution", other.getId())
                        .param("fromMonth", "2026-01")
                        .param("toMonth", "2026-03")
                        .with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/companies/{companyId}/financial-reports/working-capital-cycle/evolution", owner.getId())
                        .param("fromMonth", "2026-01")
                        .param("toMonth", "2029-02")
                        .with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WORKING_CAPITAL_CYCLE"));
    }

    @Test
    void debtAgreementsWithoutPaymentStatusKeepNcgButHideTreasury() throws Exception {
        jdbc.update("""
                INSERT INTO debt_agreements(id,company_id,business_partner_id,origin,description,amortization_system,principal_amount,
                    installment_count,input_rate,input_rate_period,fixed_installment_amount,first_due_date,effective_monthly_rate,version,created_at,updated_at)
                VALUES(?,?,NULL,'TAX','Synthetic tax installment plan','SAC',1000.00,10,0.01,'MONTHLY',NULL,DATE '2026-04-10',0.01,0,now(),now())""",
                UUID.randomUUID(), owner.getId());
        mvc.perform(get(route(owner)).param("asOf", "2026-03-31").param("baseMonths", "1").with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingCapitalNeed").value("2400.00"))
                .andExpect(jsonPath("$.treasuryBalance").value(nullValue()))
                .andExpect(jsonPath("$.permanentWorkingCapital").value(nullValue()))
                .andExpect(jsonPath("$.fleurietType").value(nullValue()))
                .andExpect(jsonPath("$.unavailableReason").value("DEBT_AGREEMENTS_WITHOUT_PAYMENT_STATUS"));
    }

    @Test
    void requiresFreshEntryAndBankPermissionsAndNeverCrossesCompanies() throws Exception {
        for (var denied : List.of(entryOnly, bankOnly)) {
            mvc.perform(get(route(owner)).param("asOf", "2026-03-31").with(user(new UserAccountPrincipal(denied))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("WORKING_CAPITAL_ACCESS_DENIED"));
        }
        mvc.perform(get(route(other)).param("asOf", "2026-03-31").with(user(new UserAccountPrincipal(reader))))
                .andExpect(status().isForbidden());
        mvc.perform(get(route(owner)).param("asOf", "2026-03-31")).andExpect(status().isUnauthorized());

        var session = new UserAccountPrincipal(reader);
        mvc.perform(get(route(owner)).param("asOf", "2026-03-31").with(user(session))).andExpect(status().isOk());
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE permission='BANK_ACCOUNT_VIEW' AND company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=? AND user_account_id=?)",
                owner.getId(), reader.getId());
        mvc.perform(get(route(owner)).param("asOf", "2026-03-31").with(user(session))).andExpect(status().isForbidden());
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        for (var months : List.of("0", "2", "24", "x")) {
            mvc.perform(get(route(owner)).param("asOf", "2026-03-31").param("baseMonths", months).with(user(new UserAccountPrincipal(reader))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_WORKING_CAPITAL"));
        }
        mvc.perform(get(route(owner)).with(user(new UserAccountPrincipal(reader)))).andExpect(status().isBadRequest());
        mvc.perform(get(route(owner)).param("asOf", "31/03/2026").with(user(new UserAccountPrincipal(reader)))).andExpect(status().isBadRequest());
    }

    private String route(Company company) {
        return "/api/companies/" + company.getId() + "/financial-reports/working-capital";
    }

    private void entry(Company company, UUID bank, UUID category, String nominal, String document, String due, String paid, String actual) {
        var doc = LocalDate.parse(document);
        var values = new FinancialEntryValues(
                FinancialDirection.valueOf(jdbc.queryForObject("SELECT direction FROM financial_categories WHERE id=?", String.class, category)),
                "Synthetic working capital entry", new BigDecimal(nominal), doc, doc, YearMonth.from(doc), LocalDate.parse(due),
                paid == null ? null : LocalDate.parse(paid), actual == null ? null : new BigDecimal(actual),
                bank, category, null, null, null, "", "SYNTHETIC", "");
        entries.saveAndFlush(new FinancialEntry(company, values, reader.getId()));
    }

    private UUID bank(Company company, String opening) {
        return banks.saveAndFlush(new BankAccount(company, "Synthetic bank", BankAccountType.CURRENT, new BigDecimal(opening), LocalDate.of(2026, 1, 1), true)).getId();
    }

    /** Classificação no grupo; a subcategoria herda (como natDe/dreDe da referência). */
    private UUID category(Company company, FinancialDirection direction, CashActivity activity, OperationalDreLine dre) {
        var group = FinancialCategory.group(company, direction, sequence++, "Synthetic " + dre + " " + activity);
        group.updateGroup("Synthetic " + dre + " " + activity, activity, dre, null);
        group = categories.saveAndFlush(group);
        return categories.saveAndFlush(FinancialCategory.subcategory(group, 1, "Synthetic child")).getId();
    }

    private Company company(String label, String document) {
        var firm = firms.saveAndFlush(new AccountingFirm("Synthetic WC Firm " + label, true));
        firmIds.add(firm.getId());
        var client = clients.saveAndFlush(new Client(firm, "Synthetic WC Client " + label, true));
        clientIds.add(client.getId());
        return companies.saveAndFlush(new Company(client, "Synthetic WC Company " + label, document));
    }

    private UserAccount account(String label) {
        var row = users.saveAndFlush(new UserAccount("Synthetic WC " + label, UUID.randomUUID() + "@example.invalid", "hash"));
        userIds.add(row.getId());
        return row;
    }

    private void grant(UserAccount account, Company company, Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(account, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, permissions));
    }
}
