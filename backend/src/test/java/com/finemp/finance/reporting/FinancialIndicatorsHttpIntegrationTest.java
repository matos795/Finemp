package com.finemp.finance.reporting;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accountingfirm.*;
import com.finemp.client.*;
import com.finemp.company.*;
import com.finemp.security.UserAccountPrincipal;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "finemp.finance.operational-dre.enabled=true",
        "finemp.finance.catalog.enabled=true",
        "finemp.finance.entries.enabled=true"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FinancialIndicatorsHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    Company owner;
    Company foreignCompany;
    UserAccount reader;
    UserAccount balanceOnly;
    final List<UUID> companyIds = new ArrayList<>();
    final List<UUID> clientIds = new ArrayList<>();
    final List<UUID> firmIds = new ArrayList<>();
    final List<UUID> userIds = new ArrayList<>();

    @BeforeEach
    void prepare() {
        owner = company("Owner", "81818181000181");
        foreignCompany = company("Foreign", "82828282000182");
        reader = user("Indicators reader");
        balanceOnly = user("Balance only");

        grant(reader, owner, Set.of(
                CompanyPermission.BALANCE_SHEET_VIEW,
                CompanyPermission.FINANCIAL_ENTRY_VIEW));
        grant(balanceOnly, owner, Set.of(CompanyPermission.BALANCE_SHEET_VIEW));
    }

    @AfterEach
    void cleanup() {
        for (var companyId : companyIds) {
            jdbc.update("""
                    DELETE FROM company_access_grant_permissions
                     WHERE company_access_grant_id IN (
                         SELECT id FROM company_access_grants WHERE company_id=?
                     )
                    """, companyId);
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", companyId);
            jdbc.update("DELETE FROM companies WHERE id=?", companyId);
        }
        for (var id : clientIds) jdbc.update("DELETE FROM clients WHERE id=?", id);
        for (var id : firmIds) jdbc.update("DELETE FROM accounting_firms WHERE id=?", id);
        for (var id : userIds) jdbc.update("DELETE FROM user_accounts WHERE id=?", id);
    }

    @Test
    void endpointRequiresBothBalanceAndFinancialReadAndKeepsCompanyIsolation() throws Exception {
        mvc.perform(get(route(owner))
                        .param("year", "2026")
                        .param("throughMonth", "7")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(reader), null, List.of()))))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.asOf").value("2026-07-31"))
                .andExpect(jsonPath("$.partial").value(true))
                .andExpect(jsonPath("$.currentLiquidity").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.roePercent").value(org.hamcrest.Matchers.nullValue()));

        mvc.perform(get(route(owner))
                        .param("year", "2026")
                        .param("throughMonth", "7")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(balanceOnly), null, List.of()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FINANCIAL_INDICATORS_ACCESS_DENIED"));

        mvc.perform(get(route(foreignCompany))
                        .param("year", "2026")
                        .param("throughMonth", "7")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(reader), null, List.of()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FINANCIAL_INDICATORS_ACCESS_DENIED"));
    }

    @Test
    void invalidPeriodIsRejectedBeforeAnyReportIsBuilt() throws Exception {
        mvc.perform(get(route(owner))
                        .param("year", "2026")
                        .param("throughMonth", "13")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(reader), null, List.of()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FINANCIAL_INDICATORS"));
    }

    private String route(Company company) {
        return "/api/companies/" + company.getId() + "/financial-reports/financial-indicators";
    }

    private Company company(String label, String taxId) {
        var firm = firms.saveAndFlush(new AccountingFirm("Synthetic Indicators Firm " + label, true));
        firmIds.add(firm.getId());
        var client = clients.saveAndFlush(new Client(firm, "Synthetic Indicators Client " + label, true));
        clientIds.add(client.getId());
        var company = companies.saveAndFlush(new Company(client, "Synthetic Indicators Company " + label, taxId));
        companyIds.add(company.getId());
        return company;
    }

    private UserAccount user(String label) {
        var user = users.saveAndFlush(new UserAccount(
                "Synthetic " + label,
                UUID.randomUUID() + "@example.invalid",
                "hash"));
        userIds.add(user.getId());
        return user;
    }

    private void grant(UserAccount user, Company company, Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(
                user,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                permissions));
    }
}
