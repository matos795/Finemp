package com.finemp.finance.reporting;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accountingfirm.*;
import com.finemp.client.*;
import com.finemp.company.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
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
class ManagerialBalanceAdjustmentIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ManagerialBalanceAdjustmentRepository adjustments;
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    Company owner;
    Company other;
    UserAccount viewer;
    UserAccount manager;
    final List<UUID> firmIds = new ArrayList<>();
    final List<UUID> clientIds = new ArrayList<>();
    final List<UUID> userIds = new ArrayList<>();

    @BeforeEach
    void prepare() {
        owner = company("Owner", "12ABC34501DE35");
        other = company("Other", "98ZYX76543WV39");
        viewer = account("Viewer");
        manager = account("Manager");
        grant(viewer, owner, Set.of(CompanyPermission.BALANCE_SHEET_VIEW));
        grant(manager, owner, Set.of(CompanyPermission.BALANCE_SHEET_MANAGE));
    }

    @AfterEach
    void clean() {
        for (var company : List.of(owner, other)) {
            jdbc.update("DELETE FROM managerial_balance_adjustments WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)", company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM companies WHERE id=?", company.getId());
        }
        for (var id : clientIds) jdbc.update("DELETE FROM clients WHERE id=?", id);
        for (var id : firmIds) jdbc.update("DELETE FROM accounting_firms WHERE id=?", id);
        for (var id : userIds) jdbc.update("DELETE FROM user_accounts WHERE id=?", id);
    }

    @Test
    void managerWritesViewerReadsAndCompaniesNeverCross() throws Exception {
        String body = """
                {
                  "group":"OTHER_CURRENT_ASSETS",
                  "description":"Depósito judicial",
                  "amount":"1234.50",
                  "validFrom":"2026-01-01",
                  "validUntil":null,
                  "expectedVersion":null
                }
                """;

        mvc.perform(post(route(owner))
                        .with(user(new UserAccountPrincipal(manager)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("1234.50"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(get(route(owner))
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].description").value("Depósito judicial"));

        mvc.perform(post(route(owner))
                        .with(user(new UserAccountPrincipal(viewer)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        mvc.perform(get(route(other))
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isForbidden());
    }

    @Test
    void validityIsInclusiveAndInactiveRowsLeaveTheAsOfProjection() throws Exception {
        var row = adjustments.saveAndFlush(new ManagerialBalanceAdjustment(
                owner,
                new ManagerialBalanceAdjustment.Values(
                        ManagerialBalanceAdjustmentGroup.OTHER_CURRENT_LIABILITIES,
                        "Obrigação específica",
                        new BigDecimal("500.00"),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 3, 31))));

        assertThatActive(LocalDate.of(2025, 12, 31), 0);
        assertThatActive(LocalDate.of(2026, 1, 1), 1);
        assertThatActive(LocalDate.of(2026, 3, 31), 1);
        assertThatActive(LocalDate.of(2026, 4, 1), 0);

        mvc.perform(post(route(owner) + "/" + row.getId() + "/deactivate")
                        .param("expectedVersion", Long.toString(row.getVersion()))
                        .with(user(new UserAccountPrincipal(manager)))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThatActive(LocalDate.of(2026, 2, 1), 0);
    }

    @Test
    void invalidValidityMoneyAndStaleVersionAreRejected() throws Exception {
        String invalid = """
                {
                  "group":"OTHER_NON_CURRENT_ASSETS",
                  "description":"Item inválido",
                  "amount":"0.00",
                  "validFrom":"2026-04-01",
                  "validUntil":"2026-03-31",
                  "expectedVersion":null
                }
                """;

        mvc.perform(post(route(owner))
                        .with(user(new UserAccountPrincipal(manager)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        var row = adjustments.saveAndFlush(new ManagerialBalanceAdjustment(
                owner,
                new ManagerialBalanceAdjustment.Values(
                        ManagerialBalanceAdjustmentGroup.OTHER_NON_CURRENT_ASSETS,
                        "Bem complementar",
                        new BigDecimal("100.00"),
                        LocalDate.of(2026, 1, 1),
                        null)));

        String update = """
                {
                  "group":"OTHER_NON_CURRENT_ASSETS",
                  "description":"Bem complementar atualizado",
                  "amount":"120.00",
                  "validFrom":"2026-01-01",
                  "validUntil":null,
                  "expectedVersion":99
                }
                """;

        mvc.perform(put(route(owner) + "/" + row.getId())
                        .with(user(new UserAccountPrincipal(manager)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MANAGERIAL_BALANCE_ADJUSTMENT_STALE_VERSION"));
    }

    private void assertThatActive(LocalDate asOf, int expected) {
        org.assertj.core.api.Assertions.assertThat(
                adjustments.findActiveAt(owner.getId(), asOf)).hasSize(expected);
    }

    private String route(Company company) {
        return "/api/companies/" + company.getId() + "/managerial-balance/adjustments";
    }

    private Company company(String label, String document) {
        var firm = firms.saveAndFlush(new AccountingFirm("Synthetic Balance Firm " + label, true));
        firmIds.add(firm.getId());
        var client = clients.saveAndFlush(new Client(firm, "Synthetic Balance Client " + label, true));
        clientIds.add(client.getId());
        return companies.saveAndFlush(new Company(client, "Synthetic Balance Company " + label, document));
    }

    private UserAccount account(String label) {
        var row = users.saveAndFlush(new UserAccount(
                "Synthetic Balance " + label,
                UUID.randomUUID() + "@example.invalid",
                "hash"));
        userIds.add(row.getId());
        return row;
    }

    private void grant(UserAccount account, Company company, Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(
                account,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                permissions));
    }
}
