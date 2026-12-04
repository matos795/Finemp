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
import java.util.Map;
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

/**
 * Saldo inicial atômico (#744). Sem @Transactional na classe: o rollback do
 * produto precisa ser o rollback real da transação do serviço, não o do teste.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryInitialStockHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void productWithoutInitialStockCreatesOnlyTheProduct() throws Exception {
        var actor = actor("inventory-initial-plain@example.invalid");
        var company = company("Synthetic Initial Plain", "37373737000160");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        create(actor, company, productJson("INI-0", null)).andExpect(status().isCreated());
        create(actor, company, productJson("INI-00", "null")).andExpect(status().isCreated());

        assertThat(products(company, "INI-0")).isEqualTo(1);
        assertThat(products(company, "INI-00")).isEqualTo(1);
        assertThat(adjustments(company)).isZero();
    }

    @Test
    void initialStockCreatesProductAndFirstInboundAdjustmentTogether() throws Exception {
        var actor = actor("inventory-initial-manager@example.invalid");
        var company = company("Synthetic Initial Manager", "37373737000160");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        String body = create(actor, company, productJson(
                        "INI-1", initialStock("10.500", "2.3456", "2026-01-15")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("INI-1"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.initialStock").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        UUID productId = UUID.fromString(extractId(body));

        Map<String, Object> row = jdbc.queryForMap("""
                select type, adjustment_date::text as adjustment_date,
                       quantity_delta::text as quantity_delta, unit_cost::text as unit_cost, reason, note
                  from inventory_adjustments
                 where company_id = ? and product_id = ?
                """, company.getId(), productId);
        assertThat(row).containsEntry("type", "INBOUND")
                .containsEntry("adjustment_date", "2026-01-15")
                .containsEntry("quantity_delta", "10.500")
                .containsEntry("unit_cost", "2.3456")
                .containsEntry("reason", "Saldo inicial");
        assertThat(row.get("note")).isNull();

        // The movement is the official InventoryAdjustment, readable by the existing API.
        mvc.perform(get("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .param("productId", productId.toString())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].type").value("INBOUND"))
                .andExpect(jsonPath("$.items[0].quantityDelta").value("10.500"))
                .andExpect(jsonPath("$.items[0].unitCost").value("2.3456"));
    }

    @Test
    void invalidInitialStockRejectsAndRollsBackTheProduct() throws Exception {
        var actor = actor("inventory-initial-invalid@example.invalid");
        var company = company("Synthetic Initial Invalid", "37373737000160");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        String[] invalid = {
                initialStock("0.000", "1.0000", "2026-01-15"),
                initialStock("-1.000", "1.0000", "2026-01-15"),
                initialStock("1.0001", "1.0000", "2026-01-15"),
                initialStock("1.000", "0.0000", "2026-01-15"),
                initialStock("1.000", "-1.0000", "2026-01-15"),
                initialStock("1.000", "1.00001", "2026-01-15"),
                initialStock("1.000", null, "2026-01-15"),
                initialStock(null, "1.0000", "2026-01-15"),
                initialStock("1.000", "1.0000", null),
                "{}",
        };

        for (int index = 0; index < invalid.length; index++) {
            String sku = "INV-" + index;
            create(actor, company, productJson(sku, invalid[index]))
                    .andExpect(status().isBadRequest());
            assertThat(products(company, sku)).as(invalid[index]).isZero();
        }
        assertThat(adjustments(company)).isZero();
    }

    @Test
    void persistenceFailureOfTheInitialAdjustmentRollsBackTheProduct() throws Exception {
        var actor = actor("inventory-initial-overflow@example.invalid");
        var company = company("Synthetic Initial Overflow", "37373737000160");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        // The product row is flushed before the initial adjustment is validated; the quantity then
        // exceeds NUMERIC(19,3) (#769) and the whole transaction, product included, must roll back.
        var response = create(actor, company, productJson(
                        "OVF-1", initialStock("12345678901234567890.000", "1.0000", "2026-01-15")))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(products(company, "OVF-1")).isZero();
        assertThat(adjustments(company)).isZero();
    }

    @Test
    void initialStockKeepsCompanyScopeAndFreshManagePermission() throws Exception {
        var manager = actor("inventory-initial-scope@example.invalid");
        var viewer = actor("inventory-initial-viewer@example.invalid");
        var owned = company("Synthetic Initial Owned", "37373737000240");
        var foreign = company("Synthetic Initial Foreign", "37373737000321");
        var access = grant(manager, owned, CompanyPermission.INVENTORY_MANAGE);
        grant(viewer, owned, CompanyPermission.INVENTORY_VIEW);
        String stock = initialStock("1.000", "1.0000", "2026-01-15");

        create(manager, foreign, productJson("SCP-1", stock)).andExpect(status().isForbidden());
        create(viewer, owned, productJson("SCP-2", stock)).andExpect(status().isForbidden());

        jdbc.update(
                "DELETE FROM company_access_grant_permissions WHERE company_access_grant_id = ?",
                access.getId());
        create(manager, owned, productJson("SCP-3", stock)).andExpect(status().isForbidden());

        assertThat(products(foreign, "SCP-1")).isZero();
        assertThat(products(owned, "SCP-2")).isZero();
        assertThat(products(owned, "SCP-3")).isZero();
        assertThat(adjustments(owned)).isZero();
        assertThat(adjustments(foreign)).isZero();
    }

    @Test
    void updateCannotEditStockThroughTheProductRegistration() throws Exception {
        var actor = actor("inventory-initial-update@example.invalid");
        var company = company("Synthetic Initial Update", "37373737000160");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);

        String body = create(actor, company, productJson("UPD-1", null))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID productId = UUID.fromString(extractId(body));

        mvc.perform(put("/api/companies/{companyId}/inventory/products/{productId}", company.getId(), productId)
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("UPD-1", initialStock("5.000", "1.0000", "2026-01-15"))
                                .replace("\"expectedVersion\":null", "\"expectedVersion\":0")))
                .andExpect(status().isBadRequest());

        assertThat(adjustments(company)).isZero();
        Long version = jdbc.queryForObject(
                "select version from inventory_products where id = ?", Long.class, productId);
        assertThat(version).isZero();
    }

    @AfterEach
    void cleanupSyntheticInventoryFixtures() {
        jdbc.update("""
                delete from inventory_adjustments
                 where company_id in (select id from companies where cnpj like '37373737%')
                """);
        jdbc.update("""
                delete from inventory_products
                 where company_id in (select id from companies where cnpj like '37373737%')
                """);
        jdbc.update("""
                delete from company_access_grants
                 where company_id in (select id from companies where cnpj like '37373737%')
                """);
        jdbc.update("delete from companies where cnpj like '37373737%'");
        jdbc.update("delete from user_accounts where email like 'inventory-initial-%@example.invalid'");
    }

    private org.springframework.test.web.servlet.ResultActions create(
            UserAccount actor, Company company, String json) throws Exception {
        return mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                .with(user(new UserAccountPrincipal(actor))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private int products(Company company, String sku) {
        return jdbc.queryForObject(
                "select count(*) from inventory_products where company_id = ? and sku = ?",
                Integer.class, company.getId(), sku);
    }

    private int adjustments(Company company) {
        return jdbc.queryForObject(
                "select count(*) from inventory_adjustments where company_id = ?",
                Integer.class, company.getId());
    }

    private static String extractId(String body) {
        var matcher = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Initial Stock User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(UserAccount actor, Company company, CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String initialStock(String quantity, String unitCost, String date) {
        return """
                {"quantity":%s,"unitCost":%s,"date":%s}
                """.formatted(quoted(quantity), quoted(unitCost), quoted(date)).trim();
    }

    /** initialStockJson == null omits the field (compatibility with the current JSON). */
    private static String productJson(String sku, String initialStockJson) {
        return """
                {
                  "sku":"%s",
                  "description":"Produto sintético",
                  "unit":"UN",
                  "salePrice":"10.00",
                  "minimumQuantity":"1.000",
                  %s
                  "expectedVersion":null
                }
                """.formatted(sku, initialStockJson == null ? "" : "\"initialStock\":" + initialStockJson + ",");
    }
}
