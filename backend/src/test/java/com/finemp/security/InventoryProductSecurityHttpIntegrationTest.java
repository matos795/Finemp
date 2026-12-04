package com.finemp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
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
class InventoryProductSecurityHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void viewerReadsButCannotCreateAndManagerCanCreate() throws Exception {
        var company = company("Synthetic Inventory Company", "66666666000215");
        var viewer = actor("inventory-viewer@example.invalid");
        var manager = actor("inventory-manager@example.invalid");

        grant(viewer, company, CompanyPermission.INVENTORY_VIEW);
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);

        mvc.perform(get("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(viewer)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("SKU-1", null)))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(manager)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("SKU-1", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("SKU-1"))
                .andExpect(jsonPath("$.salePrice").value("12.50"))
                .andExpect(jsonPath("$.minimumQuantity").value("3.000"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void skuIsUniqueInsideCompanyButReusableAcrossCompanies() throws Exception {
        var actor = actor("inventory-sku@example.invalid");
        var first = company("Synthetic Inventory First", "66666666000207");
        var second = company("Synthetic Inventory Second", "66666666000142");
        grant(actor, first, CompanyPermission.INVENTORY_MANAGE);
        grant(actor, second, CompanyPermission.INVENTORY_MANAGE);

        mvc.perform(post("/api/companies/{companyId}/inventory/products", first.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("ABC-1", null)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", first.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("abc-1", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_PRODUCT_DUPLICATE_SKU"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products", second.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("abc-1", null)))
                .andExpect(status().isCreated());
    }

    @Test
    void updateAndDeactivateRequireCurrentVersion() throws Exception {
        var actor = actor("inventory-version@example.invalid");
        var company = company("Synthetic Inventory Version", "66666666000134");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        String body = mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("VER-1", null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        var idMatcher = java.util.regex.Pattern.compile("\\\"id\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").matcher(body);
        assertThat(idMatcher.find()).isTrue();
        String id = idMatcher.group(1);

        mvc.perform(put("/api/companies/{companyId}/inventory/products/{productId}", company.getId(), id)
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("VER-1", 0L).replace("Produto sintético", "Produto atualizado")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Produto atualizado"))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/{productId}/deactivate", company.getId(), id)
                        .param("expectedVersion", "0")
                        .with(user(new UserAccountPrincipal(actor))).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_PRODUCT_STALE_VERSION"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/{productId}/deactivate", company.getId(), id)
                        .param("expectedVersion", "1")
                        .with(user(new UserAccountPrincipal(actor))).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void foreignCompanyAndFreshPermissionRevocationFailClosed() throws Exception {
        var actor = actor("inventory-scope@example.invalid");
        var owned = company("Synthetic Inventory Owned", "66666666000126");
        var foreign = company("Synthetic Inventory Foreign", "66666666000118");
        var access = grant(actor, owned, CompanyPermission.INVENTORY_MANAGE);

        mvc.perform(get("/api/companies/{companyId}/inventory/products", foreign.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isForbidden());

        jdbc.update(
                "DELETE FROM company_access_grant_permissions WHERE company_access_grant_id = ?",
                access.getId());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", owned.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("REV-1", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidScaleAndNegativeValuesAreRejected() throws Exception {
        var actor = actor("inventory-invalid@example.invalid");
        var company = company("Synthetic Inventory Invalid", "66666666000100");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("BAD-1", null).replace("\"3.000\"", "\"3.0001\"")))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("BAD-2", null).replace("\"12.50\"", "\"-1.00\"")))
                .andExpect(status().isBadRequest());

        // sale_price NUMERIC(19,2) → 17 integer digits; minimum_quantity NUMERIC(19,3) → 16.
        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("BAD-3", null).replace("\"12.50\"", "\"123456789012345678.00\"")))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("BAD-4", null).replace("\"3.000\"", "\"12345678901234567.000\"")))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("EDGE-1", null)
                                .replace("\"12.50\"", "\"99999999999999999.99\"")
                                .replace("\"3.000\"", "\"9999999999999999.999\"")))
                .andExpect(status().isCreated());
    }

    @Test
    void emptyOrShortDescriptionAndEmptyUnitAreRejected() throws Exception {
        var actor = actor("inventory-description@example.invalid");
        var company = company("Synthetic Inventory Description", "66666666000282");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        String[] invalid = {
                productJson("DESC-1", null).replace("\"Produto sintético\"", "\"\""),
                productJson("DESC-2", null).replace("\"Produto sintético\"", "\"A\""),
                productJson("DESC-3", null).replace("\"Produto sintético\"", "\"   \""),
                productJson("DESC-4", null).replace("\"UN\"", "\"\""),
        };
        for (String json : invalid) {
            mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                            .with(user(new UserAccountPrincipal(actor))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Inventory User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(UserAccount actor, Company company, CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private static String productJson(String sku, Long expectedVersion) {
        return """
                {
                  "sku":"%s",
                  "description":"Produto sintético",
                  "unit":"UN",
                  "salePrice":"12.50",
                  "minimumQuantity":"3.000",
                  "ncm":"12345678",
                  "ean":"7891234567890",
                  "expectedVersion":%s
                }
                """.formatted(sku, expectedVersion == null ? "null" : expectedVersion);
    }
}
