package com.finemp.inventory;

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
class InventoryProductImportHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    @Test
    void previewUsesSkuIdentityAndViewerCannotApply() throws Exception {
        var manager = actor("inventory-import-manager@example.invalid");
        var viewer = actor("inventory-import-viewer@example.invalid");
        var company = company("Synthetic Inventory Import", "39393939000100");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        grant(viewer, company, CompanyPermission.INVENTORY_VIEW);

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(product("SKU-1")))
                .andExpect(status().isCreated());

        String body = request(
                row("SKU-1", "Existing", null, null, null),
                row("SKU-2", "New product", null, null, null),
                row("sku-2", "Duplicate file", null, null, null),
                row("", "Missing SKU", null, null, null));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/import/preview", company.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyExists").value(1))
                .andExpect(jsonPath("$.invalid").value(3))
                .andExpect(jsonPath("$.rows[0].status").value("ALREADY_EXISTS"))
                .andExpect(jsonPath("$.rows[1].status").value("CONFLICTING_DUPLICATE"))
                .andExpect(jsonPath("$.rows[2].status").value("CONFLICTING_DUPLICATE"))
                .andExpect(jsonPath("$.rows[3].status").value("INVALID_ROW"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/import/apply", company.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(row("SKU-3", "Viewer cannot apply", null, null, null))))
                .andExpect(status().isForbidden());
    }

    @Test
    void applyCreatesProductsAndAtomicInitialStockWithoutOverwritingExisting() throws Exception {
        var manager = actor("inventory-import-apply@example.invalid");
        var company = company("Synthetic Inventory Apply", "39393939000290");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);

        mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(product("KEEP-1")))
                .andExpect(status().isCreated());

        String body = request(
                row("KEEP-1", "Should not overwrite", null, null, null),
                row("NEW-1", "Imported product", "5.250", "12.3456", "2026-07-01"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/import/apply", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.alreadyExists").value(1));

        assertThat(jdbc.queryForObject(
                "select description from inventory_products where company_id=? and lower(sku)=lower(?)",
                String.class, company.getId(), "KEEP-1")).isEqualTo("Produto existente");

        var importedId = jdbc.queryForObject(
                "select id from inventory_products where company_id=? and sku='NEW-1'",
                java.util.UUID.class, company.getId());

        var movement = jdbc.queryForMap("""
                select type,quantity_delta::text as quantity_delta,unit_cost::text as unit_cost,reason
                  from inventory_adjustments
                 where company_id=? and product_id=?
                """, company.getId(), importedId);

        assertThat(movement)
                .containsEntry("type", "INBOUND")
                .containsEntry("quantity_delta", "5.250")
                .containsEntry("unit_cost", "12.3456")
                .containsEntry("reason", "Saldo inicial");
    }

    @Test
    void previewRejectsPartialOrOverflowingInitialStockAndKeepsCompanyScope() throws Exception {
        var manager = actor("inventory-import-invalid@example.invalid");
        var company = company("Synthetic Inventory Invalid", "39393939000370");
        var foreign = company("Synthetic Inventory Foreign", "39393939000451");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);

        String body = request(
                row("BAD-1", "Partial", "1.000", null, "2026-07-01"),
                row("BAD-2", "Overflow", "12345678901234567.000", "1.0000", "2026-07-01"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/import/preview", company.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(0))
                .andExpect(jsonPath("$.invalid").value(2))
                .andExpect(jsonPath("$.rows[0].status").value("INVALID_ROW"))
                .andExpect(jsonPath("$.rows[1].status").value("INVALID_ROW"));

        mvc.perform(post("/api/companies/{companyId}/inventory/products/import/preview", foreign.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(row("FOREIGN", "Foreign", null, null, null))))
                .andExpect(status().isForbidden());
    }

    @AfterEach
    void cleanup() {
        jdbc.update("""
                delete from inventory_adjustments
                 where company_id in (select id from companies where cnpj like '39393939%')
                """);
        jdbc.update("""
                delete from inventory_products
                 where company_id in (select id from companies where cnpj like '39393939%')
                """);
        jdbc.update("""
                delete from company_access_grants
                 where company_id in (select id from companies where cnpj like '39393939%')
                """);
        jdbc.update("delete from companies where cnpj like '39393939%'");
        jdbc.update("delete from user_accounts where email like 'inventory-import-%@example.invalid'");
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Inventory Import User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount actor, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private static String product(String sku) {
        return """
                {
                  "sku":"%s",
                  "description":"Produto existente",
                  "unit":"UN",
                  "salePrice":"10.00",
                  "minimumQuantity":"1.000",
                  "expectedVersion":null
                }
                """.formatted(sku);
    }

    private static String request(String... rows) {
        return "{\"rows\":[" + String.join(",", rows) + "]}";
    }

    private static String row(
            String sku,
            String description,
            String quantity,
            String unitCost,
            String date) {
        return """
                {
                  "sku":"%s",
                  "description":"%s",
                  "unit":"UN",
                  "salePrice":"10.00",
                  "minimumQuantity":"1.000",
                  "ncm":null,
                  "ean":null,
                  "initialStockQuantity":%s,
                  "initialStockUnitCost":%s,
                  "initialStockDate":%s
                }
                """.formatted(
                sku,
                description,
                quoted(quantity),
                quoted(unitCost),
                quoted(date)).trim();
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
