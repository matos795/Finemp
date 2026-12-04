package com.finemp.success;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccountPrincipal;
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
class ClosingDecisionHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired ClosingDecisionRepository decisions;

    @Test
    void viewerReadsOnlyItsCompanyAndCannotWrite() throws Exception {
        var viewer = account("viewer");
        var companyA = company("Synthetic Decision A", "70707070000110");
        var companyB = company("Synthetic Decision B", "70707070000209");
        grant(viewer, companyA, CompanyPermission.CLIENT_SUCCESS_VIEW);
        var principal = new UserAccountPrincipal(viewer);

        mvc.perform(get("/api/companies/{companyId}/client-success/decisions", companyA.getId())
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        mvc.perform(post("/api/companies/{companyId}/client-success/decisions", companyA.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Decisão sintética"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/companies/{companyId}/client-success/decisions", companyB.getId())
                        .with(user(principal)))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerLinksActionsAndCannotDeleteDecisionWithActions() throws Exception {
        var manager = account("manager");
        var company = company("Synthetic Decision Manage", "70707070000390");
        grant(manager, company, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/decisions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Regularizar pendência",
                                  "responsible":"Equipe contábil",
                                  "startOn":"2026-12-05",
                                  "endOn":"2026-12-20",
                                  "notes":"Sem dados reais"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.version").value(0));

        var decision = decisions.findAll().getFirst();

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Executar decisão",
                                  "responsible":"Equipe contábil",
                                  "decisionId":"%s"
                                }
                                """.formatted(decision.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decisionId").value(decision.getId().toString()))
                .andExpect(jsonPath("$.decisionObjective").value("Regularizar pendência"));

        mvc.perform(delete("/api/companies/{companyId}/client-success/decisions/{decisionId}",
                        company.getId(), decision.getId())
                        .queryParam("expectedVersion", "0")
                        .with(user(principal)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_HAS_ACTIONS"));
    }

    @Test
    void actionMayRemainStandaloneAndForeignDecisionIsRejected() throws Exception {
        var manager = account("scope");
        var companyA = company("Synthetic Decision Scope A", "70707070000470");
        var companyB = company("Synthetic Decision Scope B", "70707070000551");
        grant(manager, companyA, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        grant(manager, companyB, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", companyA.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Ação avulsa",
                                  "responsible":"Equipe"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decisionId").isEmpty());

        mvc.perform(post("/api/companies/{companyId}/client-success/decisions", companyB.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Decisão de outra empresa"
                                }
                                """))
                .andExpect(status().isCreated());

        var foreignDecision = decisions.findAllByCompanyIdOrderByDecisionOnDescIdDesc(companyB.getId()).getFirst();

        mvc.perform(post("/api/companies/{companyId}/client-success/actions", companyA.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Vínculo inválido",
                                  "responsible":"Equipe",
                                  "decisionId":"%s"
                                }
                                """.formatted(foreignDecision.getId())))
                .andExpect(status().isNotFound());
    }

    @Test
    void decisionUsesOptimisticVersionAndValidDates() throws Exception {
        var manager = account("version");
        var company = company("Synthetic Decision Version", "70707070000632");
        grant(manager, company, CompanyPermission.CLIENT_SUCCESS_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/client-success/decisions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Datas inválidas",
                                  "startOn":"2026-12-20",
                                  "endOn":"2026-12-10"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/companies/{companyId}/client-success/decisions", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Decisão válida"
                                }
                                """))
                .andExpect(status().isCreated());

        var decision = decisions.findAll().getFirst();

        mvc.perform(put("/api/companies/{companyId}/client-success/decisions/{decisionId}",
                        company.getId(), decision.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Decisão encerrada",
                                  "status":"DONE",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(put("/api/companies/{companyId}/client-success/decisions/{decisionId}",
                        company.getId(), decision.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decisionOn":"2026-12-04",
                                  "objective":"Versão antiga",
                                  "status":"OPEN",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
    }

    private UserAccount account(String label) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic Decision " + label,
                "decision-" + label + "-" + UUID.randomUUID() + "@example.invalid",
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
