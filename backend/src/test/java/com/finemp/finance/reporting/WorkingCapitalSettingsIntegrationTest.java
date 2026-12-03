package com.finemp.finance.reporting;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * #697 — configuração Company-scoped de capital de giro (PME e estoque informado),
 * exatamente como a referência executável guarda {@code E.pme} e {@code E.ncgCfg.estoque}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WorkingCapitalSettingsIntegrationTest {
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    private Company owner, other;
    private UserAccount manager, viewer, outsider;
    private final List<UUID> ownUsers = new ArrayList<>(), clientIds = new ArrayList<>(), firmIds = new ArrayList<>();

    @BeforeEach void prepare() {
        owner = company("Owner", "12ABC34501DE35");
        other = company("Other", "98ZYX76543WV39");
        manager = account("Manager");
        viewer = account("Viewer");
        outsider = account("Outsider");
        grant(manager, owner, Set.of(CompanyPermission.FINANCIAL_ENTRY_MANAGE));
        grant(viewer, owner, Set.of(CompanyPermission.FINANCIAL_ENTRY_VIEW));
        grant(outsider, other, Set.of(CompanyPermission.FINANCIAL_ENTRY_MANAGE));
    }

    @AfterEach void clean() {
        for (var company : List.of(owner, other)) {
            jdbc.update("DELETE FROM access_audit_event_permissions WHERE event_id IN (SELECT id FROM access_audit_events WHERE company_id=?)", company.getId());
            jdbc.update("DELETE FROM access_audit_events WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM financial_working_capital_settings WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)", company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM companies WHERE id=?", company.getId());
        }
        for (var id : clientIds) jdbc.update("DELETE FROM clients WHERE id=?", id);
        for (var id : firmIds) jdbc.update("DELETE FROM accounting_firms WHERE id=?", id);
        for (var id : ownUsers) {
            jdbc.update("DELETE FROM access_audit_event_permissions WHERE event_id IN (SELECT id FROM access_audit_events WHERE actor_user_account_id=? OR subject_user_account_id=?)", id, id);
            jdbc.update("DELETE FROM access_audit_events WHERE actor_user_account_id=? OR subject_user_account_id=?", id, id);
            jdbc.update("DELETE FROM user_accounts WHERE id=?", id);
        }
    }

    @Test void unconfiguredCompanyReturnsExplicitNullsAndNeverInventsADefault() throws Exception {
        mvc.perform(get(route(owner)).with(user(principal(viewer))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.companyId").value(owner.getId().toString()))
                .andExpect(jsonPath("$.inventoryDays").value(nullValue()))
                .andExpect(jsonPath("$.informedInventoryAmount").value(nullValue()))
                .andExpect(jsonPath("$.version").value(nullValue()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_working_capital_settings WHERE company_id=?", Integer.class, owner.getId())).isZero();
    }

    @Test void createAndUpdateUseOptimisticVersionAndExactMoney() throws Exception {
        save(manager, owner, "{\"inventoryDays\":30,\"informedInventoryAmount\":\"1234567.89\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryDays").value(30))
                .andExpect(jsonPath("$.informedInventoryAmount").value("1234567.89"))
                .andExpect(jsonPath("$.version").value(0));
        // first write cannot be repeated blindly: the row now exists
        save(manager, owner, "{\"inventoryDays\":31}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        save(manager, owner, "{\"inventoryDays\":0,\"informedInventoryAmount\":null,\"expectedVersion\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryDays").value(0))
                .andExpect(jsonPath("$.informedInventoryAmount").value(nullValue()))
                .andExpect(jsonPath("$.version").value(1));
        save(manager, owner, "{\"inventoryDays\":5,\"expectedVersion\":0}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        mvc.perform(get(route(owner)).with(user(principal(viewer))))
                .andExpect(jsonPath("$.inventoryDays").value(0)).andExpect(jsonPath("$.version").value(1));
    }

    @Test void expectedVersionForMissingRowIsAConflict() throws Exception {
        save(manager, owner, "{\"inventoryDays\":10,\"expectedVersion\":0}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_working_capital_settings WHERE company_id=?", Integer.class, owner.getId())).isZero();
    }

    @Test void pmeAndInventoryFollowTheReferenceLimitsWithoutSilentCoercion() throws Exception {
        for (var body : List.of(
                "{\"inventoryDays\":-1}",
                "{\"inventoryDays\":3651}",
                "{\"inventoryDays\":12.5}",
                "{\"inventoryDays\":\"abc\"}",
                "{\"informedInventoryAmount\":\"0\"}",
                "{\"informedInventoryAmount\":\"0.00\"}",
                "{\"informedInventoryAmount\":\"-0.01\"}",
                "{\"informedInventoryAmount\":\"1.001\"}",
                "{\"informedInventoryAmount\":\"10000000000000000.00\"}",
                "{\"informedInventoryAmount\":\"abc\"}",
                "{\"expectedVersion\":-1}")) {
            save(manager, owner, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_WORKING_CAPITAL_SETTINGS"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_working_capital_settings WHERE company_id=?", Integer.class, owner.getId())).isZero();

        save(manager, owner, "{\"inventoryDays\":3650,\"informedInventoryAmount\":\"0.01\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryDays").value(3650))
                .andExpect(jsonPath("$.informedInventoryAmount").value("0.01"));
        save(manager, owner, "{\"inventoryDays\":null,\"informedInventoryAmount\":\"9999999999999999.99\",\"expectedVersion\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryDays").value(nullValue()))
                .andExpect(jsonPath("$.informedInventoryAmount").value("9999999999999999.99"));
        save(manager, owner, "{\"informedInventoryAmount\":\"1.5\",\"expectedVersion\":1}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.informedInventoryAmount").value("1.50"));
    }

    @Test void everyWriteIsAuditedWithBeforeAndAfterState() throws Exception {
        save(manager, owner, "{\"inventoryDays\":30}").andExpect(status().isOk());
        save(manager, owner, "{\"inventoryDays\":45,\"informedInventoryAmount\":\"100.00\",\"expectedVersion\":0}").andExpect(status().isOk());
        var events = jdbc.queryForList("""
                SELECT action, resource_type, resource_id, actor_user_account_id, before_state, after_state, command_id
                FROM access_audit_events WHERE company_id=? ORDER BY occurred_at, id""", owner.getId());
        assertThat(events).hasSize(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.get("action")).isEqualTo("FINANCIAL_WORKING_CAPITAL_SETTINGS_UPDATED");
            assertThat(event.get("resource_type")).isEqualTo("FINANCIAL_WORKING_CAPITAL_SETTINGS");
            assertThat(event.get("resource_id")).isEqualTo(owner.getId());
            assertThat(event.get("actor_user_account_id")).isEqualTo(manager.getId());
            assertThat(event.get("command_id")).isNotNull();
        });
        assertThat(events.get(0).get("before_state").toString()).contains("\"inventoryDays\":null", "\"version\":null");
        assertThat(events.get(0).get("after_state").toString()).contains("\"inventoryDays\":30", "\"version\":0");
        assertThat(events.get(1).get("before_state").toString()).contains("\"inventoryDays\":30");
        assertThat(events.get(1).get("after_state").toString()).contains("\"inventoryDays\":45", "\"informedInventoryAmount\":\"100.00\"", "\"version\":1");
    }

    @Test void companiesAreIsolated() throws Exception {
        save(manager, owner, "{\"inventoryDays\":30}").andExpect(status().isOk());
        save(outsider, other, "{\"inventoryDays\":60}").andExpect(status().isOk());

        mvc.perform(get(route(other)).with(user(principal(manager)))).andExpect(status().isForbidden());
        save(manager, other, "{\"inventoryDays\":1,\"expectedVersion\":0}").andExpect(status().isForbidden());
        mvc.perform(get(route(owner)).with(user(principal(outsider)))).andExpect(status().isForbidden());

        mvc.perform(get(route(owner)).with(user(principal(manager)))).andExpect(jsonPath("$.inventoryDays").value(30));
        mvc.perform(get(route(other)).with(user(principal(outsider)))).andExpect(jsonPath("$.inventoryDays").value(60));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND actor_user_account_id=?",
                Integer.class, other.getId(), manager.getId())).isZero();
    }

    @Test void viewerReadsButCannotWriteAndRevocationAppliesInTheSameSession() throws Exception {
        mvc.perform(get(route(owner)).with(user(principal(viewer)))).andExpect(status().isOk());
        save(viewer, owner, "{\"inventoryDays\":30}").andExpect(status().isForbidden());
        mvc.perform(get(route(owner))).andExpect(status().isUnauthorized());

        var session = principal(manager);
        mvc.perform(putRequest(owner, "{\"inventoryDays\":30}").with(user(session)).with(csrf())).andExpect(status().isOk());
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=? AND user_account_id=?)",
                owner.getId(), manager.getId());
        mvc.perform(putRequest(owner, "{\"inventoryDays\":31,\"expectedVersion\":0}").with(user(session)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get(route(owner)).with(user(session))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT inventory_days FROM financial_working_capital_settings WHERE company_id=?", Integer.class, owner.getId())).isEqualTo(30);
    }

    @Test void cycleUsesPersistedPmeOnlyWhenTheRequestDoesNotInformOne() throws Exception {
        String cycle = "/api/companies/" + owner.getId() + "/financial-reports/working-capital-cycle";
        mvc.perform(get(cycle).with(user(principal(viewer))).param("from", "2026-01-01").param("to", "2026-01-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryDays").value(nullValue()))
                .andExpect(jsonPath("$.inventoryDaysSource").value("NONE"));
        save(manager, owner, "{\"inventoryDays\":20}").andExpect(status().isOk());
        mvc.perform(get(cycle).with(user(principal(viewer))).param("from", "2026-01-01").param("to", "2026-01-31"))
                .andExpect(jsonPath("$.inventoryDays").value("20.00"))
                .andExpect(jsonPath("$.inventoryDaysSource").value("SETTINGS"));
        mvc.perform(get(cycle).with(user(principal(viewer))).param("from", "2026-01-01").param("to", "2026-01-31").param("inventoryDays", "7"))
                .andExpect(jsonPath("$.inventoryDays").value("7.00"))
                .andExpect(jsonPath("$.inventoryDaysSource").value("REQUEST"));
    }

    private ResultActions save(UserAccount actor, Company company, String body) throws Exception {
        return mvc.perform(putRequest(company, body).with(user(principal(actor))).with(csrf()));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder putRequest(Company company, String body) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(route(company))
                .contentType("application/json").content(body);
    }

    private Company company(String suffix, String document) {
        var firm = firms.saveAndFlush(new AccountingFirm("Synthetic WCS Firm " + suffix, true)); firmIds.add(firm.getId());
        var client = clients.saveAndFlush(new Client(firm, "Synthetic WCS Client " + suffix, true)); clientIds.add(client.getId());
        return companies.saveAndFlush(new Company(client, "Synthetic WCS Company " + suffix, document));
    }

    private UserAccount account(String name) {
        var row = users.saveAndFlush(new UserAccount("Synthetic WCS " + name, UUID.randomUUID() + "@example.invalid", "hash"));
        ownUsers.add(row.getId());
        return row;
    }

    private void grant(UserAccount account, Company company, Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(account, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, permissions));
    }

    private UserAccountPrincipal principal(UserAccount account) { return new UserAccountPrincipal(account); }

    private String route(Company company) { return "/api/companies/" + company.getId() + "/financial-reports/working-capital-settings"; }
}
