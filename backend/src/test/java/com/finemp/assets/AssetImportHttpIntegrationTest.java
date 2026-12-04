package com.finemp.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccountPrincipal;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AssetImportHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    @Test
    void viewerPreviewsButCannotApplyAndCompanyScopeIsEnforced() throws Exception {
        var viewer = actor("asset-import-viewer@example.invalid");
        var owned = company("Synthetic Asset Import", "40404040000120");
        var foreign = company("Synthetic Asset Foreign", "40404040000200");
        grant(viewer, owned, CompanyPermission.ASSET_VIEW);

        String body = request(row("PAT-1", "Notebook importado"));

        mvc.perform(post("/api/companies/{companyId}/assets/import/preview", owned.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(1));

        mvc.perform(post("/api/companies/{companyId}/assets/import/apply", owned.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/companies/{companyId}/assets/import/preview", foreign.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCreatesOnlyNewTagsAndNeverOverwritesExistingAsset() throws Exception {
        var manager = actor("asset-import-manager@example.invalid");
        var company = company("Synthetic Asset Import Manager", "40404040000382");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        mvc.perform(post("/api/companies/{companyId}/assets", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asset("KEEP-1", "Bem existente")))
                .andExpect(status().isCreated());

        String body = request(
                row("KEEP-1", "Não sobrescrever"),
                row("NEW-1", "Bem novo"));

        mvc.perform(post("/api/companies/{companyId}/assets/import/preview", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(1))
                .andExpect(jsonPath("$.alreadyExists").value(1));

        mvc.perform(post("/api/companies/{companyId}/assets/import/apply", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.alreadyExists").value(1));

        assertThat(jdbc.queryForObject(
                "select description from assets where company_id=? and lower(asset_tag)=lower(?)",
                String.class, company.getId(), "KEEP-1")).isEqualTo("Bem existente");
        assertThat(jdbc.queryForObject(
                "select count(*) from assets where company_id=?",
                Integer.class, company.getId())).isEqualTo(2);
    }

    @Test
    void previewRejectsDuplicateTagsAndInvalidDomainValues() throws Exception {
        var manager = actor("asset-import-invalid@example.invalid");
        var company = company("Synthetic Asset Import Invalid", "40404040000463");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        String body = request(
                row("DUP-1", "Primeiro"),
                row("dup-1", "Segundo"),
                """
                {
                  "assetTag":"BAD-1",
                  "description":"Valor inválido",
                  "category":"IT",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"123456789012345678.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true
                }
                """);

        mvc.perform(post("/api/companies/{companyId}/assets/import/preview", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(0))
                .andExpect(jsonPath("$.invalid").value(3))
                .andExpect(jsonPath("$.rows[0].status").value("CONFLICTING_DUPLICATE"))
                .andExpect(jsonPath("$.rows[1].status").value("CONFLICTING_DUPLICATE"))
                .andExpect(jsonPath("$.rows[2].status").value("INVALID_ROW"));
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Asset Import User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount actor, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private static String request(String... rows) {
        return "{\"rows\":[" + String.join(",", rows) + "]}";
    }

    private static String row(String tag, String description) {
        return """
                {
                  "assetTag":"%s",
                  "description":"%s",
                  "category":"IT",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true
                }
                """.formatted(tag, description);
    }

    private static String asset(String tag, String description) {
        return """
                {
                  "assetTag":"%s",
                  "description":"%s",
                  "category":"IT",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true,
                  "status":"IN_USE",
                  "expectedVersion":null
                }
                """.formatted(tag, description);
    }

}
