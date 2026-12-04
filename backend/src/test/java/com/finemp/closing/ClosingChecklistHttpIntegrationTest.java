package com.finemp.closing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.CompanyAccessGrant;
import com.finemp.access.CompanyAccessGrantRepository;
import com.finemp.access.CompanyAccessRole;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CostCenterScope;
import com.finemp.access.UserAccount;
import com.finemp.access.UserAccountRepository;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccountPrincipal;
import java.time.LocalDate;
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
class ClosingChecklistHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired ClosingChecklistItemRepository items;

    @Test
    void viewerReadsOnlyItsCompanyAndCannotWrite() throws Exception {
        var viewer = account("viewer");
        var companyA = company("Synthetic Closing A", "50505050000111");
        var companyB = company("Synthetic Closing B", "50505050000200");
        grant(viewer, companyA, CompanyPermission.CLOSING_CHECKLIST_VIEW);

        var principal = new UserAccountPrincipal(viewer);

        mvc.perform(get("/api/companies/{companyId}/closing-checklist", companyA.getId())
                        .queryParam("competence", "2026-12")
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        mvc.perform(post("/api/companies/{companyId}/closing-checklist", companyA.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competence":"2026-12",
                                  "title":"Conferir bancos"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/companies/{companyId}/closing-checklist", companyB.getId())
                        .queryParam("competence", "2026-12")
                        .with(user(principal)))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCreatesUpdatesByVersionAndKeepsCompetenceHistory() throws Exception {
        var manager = account("manager");
        var company = company("Synthetic Closing Manage", "50505050000390");
        grant(manager, company, CompanyPermission.CLOSING_CHECKLIST_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/closing-checklist", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competence":"2026-12",
                                  "title":"Conferir impostos",
                                  "responsible":"Equipe contábil",
                                  "notes":"Evidência sintética não anexada"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.competence").value("2026-12"))
                .andExpect(jsonPath("$.title").value("Conferir impostos"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.version").value(0));

        var stored = items
                .findAllByCompanyIdAndCompetenceMonthOrderByCreatedAtAscIdAsc(
                        company.getId(), LocalDate.of(2026, 12, 1))
                .getFirst();

        mvc.perform(put("/api/companies/{companyId}/closing-checklist/{itemId}",
                        company.getId(), stored.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Conferir impostos",
                                  "status":"DONE",
                                  "responsible":"Equipe contábil",
                                  "notes":"Conferido",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(put("/api/companies/{companyId}/closing-checklist/{itemId}",
                        company.getId(), stored.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Tentativa obsoleta",
                                  "status":"PENDING",
                                  "expectedVersion":0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        mvc.perform(get("/api/companies/{companyId}/closing-checklist", company.getId())
                        .queryParam("competence", "2027-01")
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        var persisted = items.findLockedByIdAndCompanyId(stored.getId(), company.getId()).orElseThrow();
        assertThat(persisted.getCompetenceMonth()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(persisted.getStatus()).isEqualTo(ClosingChecklistStatus.DONE);
    }

    @Test
    void managerDeletesOnlyWithCurrentVersionAndInvalidMonthIsRejected() throws Exception {
        var manager = account("delete");
        var company = company("Synthetic Closing Delete", "50505050000471");
        grant(manager, company, CompanyPermission.CLOSING_CHECKLIST_MANAGE);
        var principal = new UserAccountPrincipal(manager);

        mvc.perform(post("/api/companies/{companyId}/closing-checklist", company.getId())
                        .with(user(principal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "competence":"2026-11",
                                  "title":"Conferir estoque"
                                }
                                """))
                .andExpect(status().isCreated());

        var stored = items
                .findAllByCompanyIdAndCompetenceMonthOrderByCreatedAtAscIdAsc(
                        company.getId(), LocalDate.of(2026, 11, 1))
                .getFirst();

        mvc.perform(delete("/api/companies/{companyId}/closing-checklist/{itemId}",
                        company.getId(), stored.getId())
                        .queryParam("expectedVersion", "1")
                        .with(user(principal)).with(csrf()))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/companies/{companyId}/closing-checklist/{itemId}",
                        company.getId(), stored.getId())
                        .queryParam("expectedVersion", "0")
                        .with(user(principal)).with(csrf()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/companies/{companyId}/closing-checklist", company.getId())
                        .queryParam("competence", "2026-13")
                        .with(user(principal)))
                .andExpect(status().isBadRequest());
    }

    private UserAccount account(String label) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic Closing " + label,
                "closing-" + label + "-" + UUID.randomUUID() + "@example.invalid",
                "synthetic-existing-hash",
                Set.of()));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount actor, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                actor,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }
}
