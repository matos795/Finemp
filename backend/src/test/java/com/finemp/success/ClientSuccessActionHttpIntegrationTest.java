package com.finemp.success;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccountPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ClientSuccessActionHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired ClientSuccessActionRepository actions;

    @Test
    void viewerReadsOnlyItsCompanyAndCannotWrite() throws Exception {
        var viewer = account("viewer");
        var companyA = company("Synthetic Success A", "60606060000111");
        var companyB = company("Synthetic Success B", "60606060000200");
        grant(viewer, companyA, CompanyPermission.CLIENT_SUCCESS_VIEW);
        var principal = new UserAccountPrincipal(viewer);

        mvc.perform(get("/api/companies/{companyId}/client-success/actions", companyA.getId())
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", companyA.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Revisar pendência",
                                  "responsible":"Equipe"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/companies/{companyId}/client-success/actions", companyB.getId())
                        .with(user(principal)))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCreatesTracksCompletionAndUsesOptimisticVersion() throws Exception {
        var manager = account("manager");
        var company = company("Synthetic Success Manage", "60606060000390");
        grant(manager, company, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Regularizar documento",
                                  "description":"Ação sintética",
                                  "responsible":"Equipe contábil",
                                  "startOn":"2026-12-01",
                                  "dueOn":"2026-12-20",
                                  "notes":"Sem dados reais"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.completedAt").isEmpty())
                .andExpect(jsonPath("$.version").value(0));

        var stored = actions.findAll().getFirst();

        mvc.perform(put("/api/companies/{companyId}/client-success/actions/{actionId}",
                        company.getId(), stored.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Regularizar documento",
                                  "description":"Ação sintética",
                                  "responsible":"Equipe contábil",
                                  "status":"DONE",
                                  "startOn":"2026-12-01",
                                  "dueOn":"2026-12-20",
                                  "notes":"Concluída",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(put("/api/companies/{companyId}/client-success/actions/{actionId}",
                        company.getId(), stored.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Versão antiga",
                                  "responsible":"Equipe contábil",
                                  "status":"OPEN",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        var updated = actions.findLockedByIdAndCompanyId(stored.getId(), company.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(ClientSuccessActionStatus.DONE);
        assertThat(updated.getCompletedAt()).isNotNull();
    }

    @Test
    void managerCanFilterAndInvalidDatesAreRejected() throws Exception {
        var manager = account("filters");
        var company = company("Synthetic Success Filters", "60606060000471");
        grant(manager, company, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Ação aberta",
                                  "responsible":"Joana Teste",
                                  "startOn":"2026-12-20",
                                  "dueOn":"2026-12-10"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Ação válida",
                                  "responsible":"Joana Teste"
                                }
                                """))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/companies/{companyId}/client-success/actions", company.getId())
                        .queryParam("status", "OPEN")
                        .queryParam("responsible", "joana")
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].responsible").value("Joana Teste"));
    }

    @Test
    void summaryAggregatesAllCompanyActionsByResponsibleAndStatus() throws Exception {
        var viewer = account("summary");
        var companyA = company("Synthetic Success Summary A", "60606060000633");
        var companyB = company("Synthetic Success Summary B", "60606060000714");
        grant(viewer, companyA, CompanyPermission.CLIENT_SUCCESS_VIEW);
        var now = Instant.parse("2026-12-04T12:00:00Z");

        var open = new ClientSuccessAction(
                companyA, "Aberta", null, "Equipe Fiscal ", null, null, null, now);
        var inProgress = new ClientSuccessAction(
                companyA, "Em andamento", null, "Equipe Fiscal", null, null, null, now);
        inProgress.replace(
                "Em andamento", null, "Equipe Fiscal", ClientSuccessActionStatus.IN_PROGRESS,
                null, null, null, now);
        var done = new ClientSuccessAction(
                companyA, "Concluída", null, "Joana", null, null, null, now);
        done.replace(
                "Concluída", null, "Joana", ClientSuccessActionStatus.DONE,
                null, null, null, now);
        var foreign = new ClientSuccessAction(
                companyB, "Outra empresa", null, "Equipe Fiscal", null, null, null, now);

        actions.saveAllAndFlush(List.of(open, inProgress, done, foreign));

        mvc.perform(get("/api/companies/{companyId}/client-success/actions/summary", companyA.getId())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].responsible").value("Equipe Fiscal"))
                .andExpect(jsonPath("$[0].open").value(1))
                .andExpect(jsonPath("$[0].inProgress").value(1))
                .andExpect(jsonPath("$[0].done").value(0))
                .andExpect(jsonPath("$[0].canceled").value(0))
                .andExpect(jsonPath("$[0].total").value(2))
                .andExpect(jsonPath("$[1].responsible").value("Joana"))
                .andExpect(jsonPath("$[1].done").value(1))
                .andExpect(jsonPath("$[1].total").value(1));

        mvc.perform(get("/api/companies/{companyId}/client-success/actions/summary", companyB.getId())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteRequiresCurrentVersion() throws Exception {
        var manager = account("delete");
        var company = company("Synthetic Success Delete", "60606060000552");
        grant(manager, company, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Ação para excluir",
                                  "responsible":"Equipe"
                                }
                                """))
                .andExpect(status().isCreated());

        var stored = actions.findAll().getFirst();

        mvc.perform(delete("/api/companies/{companyId}/client-success/actions/{actionId}",
                        company.getId(), stored.getId())
                        .queryParam("expectedVersion", "1")
                        .with(user(principal)).with(csrf()))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/companies/{companyId}/client-success/actions/{actionId}",
                        company.getId(), stored.getId())
                        .queryParam("expectedVersion", "0")
                        .with(user(principal)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    private UserAccount account(String label) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic Success " + label,
                "success-" + label + "-" + UUID.randomUUID() + "@example.invalid",
                "synthetic-existing-hash",
                Set.of()));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount user, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                user,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }
}
