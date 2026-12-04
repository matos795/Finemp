package com.finemp.finance.reporting.balance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccount;
import com.finemp.security.UserAccountPrincipal;
import com.finemp.security.UserAccountRepository;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ManagerialBalanceAdjustmentHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void managerCreatesExactDecimalAndBalanceViewerReadsIt() throws Exception {
        var manager = actor("balance-adjust-manager@example.invalid");
        var viewer = actor("balance-adjust-viewer@example.invalid");
        var company = company("Synthetic Balance Adjust", "38383838000110");
        grant(manager, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE);
        grant(viewer, company, CompanyPermission.BALANCE_SHEET_VIEW);

        mvc.perform(post("/api/companies/{companyId}/managerial-balance/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(
                                "Crédito fiscal",
                                "OUTROS_CREDITOS",
                                "1234.50",
                                "2026-01-01",
                                null,
                                null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Crédito fiscal"))
                .andExpect(jsonPath("$.group").value("OUTROS_CREDITOS"))
                .andExpect(jsonPath("$.amount").value("1234.50"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(get("/api/companies/{companyId}/managerial-balance/adjustments", company.getId())
                        .param("active", "true")
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amount").value("1234.50"));
    }

    @Test
    void asOfUsesInclusiveValidityAndNeverLeaksAnotherCompany() throws Exception {
        var manager = actor("balance-adjust-scope@example.invalid");
        var company = company("Synthetic Balance Scope", "38383838000209");
        var foreign = company("Synthetic Balance Foreign", "38383838000390");
        grant(manager, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE);

        create(manager, company, json(
                "Vigente junho", "BENS_DIREITOS", "100.00",
                "2026-01-01", "2026-06-30", null)).andExpect(status().isCreated());
        create(manager, company, json(
                "Começa julho", "OUTRAS_OBRIGACOES_CP", "50.00",
                "2026-07-01", null, null)).andExpect(status().isCreated());

        mvc.perform(get("/api/companies/{companyId}/managerial-balance/adjustments", company.getId())
                        .param("active", "true")
                        .param("asOf", "2026-06-30")
                        .with(user(new UserAccountPrincipal(manager))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].description").value("Vigente junho"));

        mvc.perform(get("/api/companies/{companyId}/managerial-balance/adjustments", foreign.getId())
                        .with(user(new UserAccountPrincipal(manager))))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidAmountOrValidityIsBadRequestAndWritesNothing() throws Exception {
        var manager = actor("balance-adjust-invalid@example.invalid");
        var company = company("Synthetic Balance Invalid", "38383838000470");
        grant(manager, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE);

        create(manager, company, json(
                "Zero", "OUTROS_CREDITOS", "0.00",
                "2026-01-01", null, null)).andExpect(status().isBadRequest());

        create(manager, company, json(
                "Período inválido", "OUTRAS_OBRIGACOES_LP", "10.00",
                "2026-02-01", "2026-01-31", null)).andExpect(status().isBadRequest());

        create(manager, company, json(
                "Precisão excedida", "BENS_DIREITOS", "123456789012345678.00",
                "2026-01-01", null, null)).andExpect(status().isBadRequest());

        assertThat(count(company)).isZero();
    }

    @Test
    void optimisticVersionProtectsEditAndDeactivatePreservesHistory() throws Exception {
        var manager = actor("balance-adjust-version@example.invalid");
        var company = company("Synthetic Balance Version", "38383838000551");
        grant(manager, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE);

        String body = create(manager, company, json(
                "Obrigação", "OUTRAS_OBRIGACOES_CP", "300.00",
                "2026-01-01", null, null))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(extract(body, "id"));

        mvc.perform(put(
                        "/api/companies/{companyId}/managerial-balance/adjustments/{id}",
                        company.getId(), id)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(
                                "Obrigação editada",
                                "OUTRAS_OBRIGACOES_CP",
                                "350.00",
                                "2026-01-01",
                                null,
                                0L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(put(
                        "/api/companies/{companyId}/managerial-balance/adjustments/{id}",
                        company.getId(), id)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(
                                "Edição velha",
                                "OUTRAS_OBRIGACOES_CP",
                                "400.00",
                                "2026-01-01",
                                null,
                                0L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code")
                        .value("MANAGERIAL_BALANCE_ADJUSTMENT_STALE_VERSION"));

        mvc.perform(post(
                        "/api/companies/{companyId}/managerial-balance/adjustments/{id}/deactivate",
                        company.getId(), id)
                        .param("expectedVersion", "1")
                        .with(user(new UserAccountPrincipal(manager))).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(count(company)).isEqualTo(1);
        mvc.perform(get("/api/companies/{companyId}/managerial-balance/adjustments", company.getId())
                        .param("active", "true")
                        .with(user(new UserAccountPrincipal(manager))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @AfterEach
    void cleanup() {
        jdbc.update("""
                delete from managerial_balance_adjustments
                 where company_id in (select id from companies where cnpj like '38383838%')
                """);
        jdbc.update("""
                delete from company_access_grants
                 where company_id in (select id from companies where cnpj like '38383838%')
                """);
        jdbc.update("delete from companies where cnpj like '38383838%'");
        jdbc.update("delete from user_accounts where email like 'balance-adjust-%@example.invalid'");
    }

    private org.springframework.test.web.servlet.ResultActions create(
            UserAccount actor,
            Company company,
            String json) throws Exception {
        return mvc.perform(post(
                        "/api/companies/{companyId}/managerial-balance/adjustments",
                        company.getId())
                .with(user(new UserAccountPrincipal(actor))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private int count(Company company) {
        return jdbc.queryForObject(
                "select count(*) from managerial_balance_adjustments where company_id = ?",
                Integer.class,
                company.getId());
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Balance User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(
            UserAccount actor,
            Company company,
            CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }

    private static String json(
            String description,
            String group,
            String amount,
            String validFrom,
            String validUntil,
            Long expectedVersion) {
        return """
                {
                  "description":"%s",
                  "group":"%s",
                  "amount":"%s",
                  "validFrom":"%s",
                  "validUntil":%s,
                  "expectedVersion":%s
                }
                """.formatted(
                description,
                group,
                amount,
                validFrom,
                validUntil == null ? "null" : "\\\"" + validUntil + "\\\"",
                expectedVersion == null ? "null" : expectedVersion);
    }

    private static String extract(String json, String field) {
        var matcher = java.util.regex.Pattern
                .compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(json);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
