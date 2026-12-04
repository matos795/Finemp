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
import java.math.BigDecimal;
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
class InventoryAdjustmentSecurityHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void managerPersistsInboundOutboundAndCountWhileViewerCannotWrite() throws Exception {
        var company = company("Synthetic Adjustment Company", "55555555000191");
        var viewer = actor("inventory-adjustment-viewer@example.invalid");
        var manager = actor("inventory-adjustment-manager@example.invalid");
        grant(viewer, company, CompanyPermission.INVENTORY_VIEW);
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);

        UUID productId = createProduct(manager, company, "ADJ-1");

        mvc.perform(get("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(productId, "2026-01-01", "10.000", "5.0000", null)))
                .andExpect(status().isForbidden());

        createAdjustment(manager, company, inboundJson(
                productId, "2026-01-01", "10.000", "5.0000", null));
        createAdjustment(manager, company, outboundJson(
                productId, "2026-01-02", "3.000", null));
        createAdjustment(manager, company, countJson(
                productId, "2026-01-03", "4.000", null));

        var deltas = jdbc.query(
                """
                select quantity_delta
                  from inventory_adjustments
                 where company_id = ? and product_id = ?
                 order by adjustment_date, movement_sequence
                """,
                (rs, row) -> rs.getBigDecimal(1),
                company.getId(), productId);

        assertThat(deltas)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("10.000"),
                        new BigDecimal("-3.000"),
                        new BigDecimal("-3.000"));
    }

    @Test
    void retroactiveNegativeHistoryIsRejectedAndRolledBack() throws Exception {
        var actor = actor("inventory-negative@example.invalid");
        var company = company("Synthetic Negative Company", "55555555000183");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "NEG-1");

        createAdjustment(actor, company, inboundJson(
                productId, "2026-01-10", "5.000", "2.0000", null));

        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(outboundJson(productId, "2026-01-05", "1.000", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_NEGATIVE_HISTORY"));

        Integer count = jdbc.queryForObject(
                "select count(*) from inventory_adjustments where company_id = ? and product_id = ?",
                Integer.class,
                company.getId(), productId);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void retroactiveUpdateAndDeleteCannotBreakLaterHistoryAndKeepPriorState() throws Exception {
        var actor = actor("inventory-rollback@example.invalid");
        var company = company("Synthetic Rollback Company", "55555555000175");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "ROLL-1");

        UUID first = createAdjustment(actor, company, inboundJson(
                productId, "2026-02-01", "10.000", "4.0000", null));
        createAdjustment(actor, company, outboundJson(
                productId, "2026-02-02", "8.000", null));

        mvc.perform(put("/api/companies/{companyId}/inventory/adjustments/{adjustmentId}",
                        company.getId(), first)
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(productId, "2026-02-01", "5.000", "4.0000", 0L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_NEGATIVE_HISTORY"));

        BigDecimal original = jdbc.queryForObject(
                "select quantity_delta from inventory_adjustments where id = ?",
                BigDecimal.class,
                first);
        assertThat(original).isEqualByComparingTo("10.000");

        mvc.perform(delete("/api/companies/{companyId}/inventory/adjustments/{adjustmentId}",
                        company.getId(), first)
                        .param("expectedVersion", "0")
                        .with(user(new UserAccountPrincipal(actor))).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_NEGATIVE_HISTORY"));

        Integer stillThere = jdbc.queryForObject(
                "select count(*) from inventory_adjustments where id = ?",
                Integer.class,
                first);
        assertThat(stillThere).isEqualTo(1);
    }

    @Test
    void deletingCostBasisCannotOrphanALaterCostlessInbound() throws Exception {
        var actor = actor("inventory-adjustment-cost-history@example.invalid");
        var company = company("Synthetic Cost History Company", "55555555000132");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "COST-1");

        UUID priced = createAdjustment(actor, company, inboundJson(
                productId, "2026-02-10", "10.000", "5.0000", null));
        createAdjustment(actor, company, inboundJson(
                productId, "2026-02-10", "5.000", null, null));

        mvc.perform(delete("/api/companies/{companyId}/inventory/adjustments/{adjustmentId}",
                        company.getId(), priced)
                        .param("expectedVersion", "0")
                        .with(user(new UserAccountPrincipal(actor))).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_COST_HISTORY_INVALID"));

        Integer count = jdbc.queryForObject(
                "select count(*) from inventory_adjustments where company_id = ? and product_id = ?",
                Integer.class,
                company.getId(), productId);
        assertThat(count).isEqualTo(2);
    }

    @Test
    void sameDaySequenceIsStableAndCountUsesPriorSameDayMovements() throws Exception {
        var actor = actor("inventory-sequence@example.invalid");
        var company = company("Synthetic Sequence Company", "55555555000167");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "SEQ-1");

        createAdjustment(actor, company, inboundJson(
                productId, "2026-03-01", "8.000", "3.0000", null));
        createAdjustment(actor, company, outboundJson(
                productId, "2026-03-01", "2.000", null));
        createAdjustment(actor, company, countJson(
                productId, "2026-03-01", "7.000", null));

        var rows = jdbc.query(
                """
                select movement_sequence, quantity_delta
                  from inventory_adjustments
                 where company_id = ? and product_id = ?
                 order by adjustment_date, movement_sequence
                """,
                (rs, row) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)},
                company.getId(), productId);

        assertThat(rows).hasSize(3);
        assertThat((long) rows.get(0)[0]).isLessThan((long) rows.get(1)[0]);
        assertThat((long) rows.get(1)[0]).isLessThan((long) rows.get(2)[0]);
        assertThat((BigDecimal) rows.get(2)[1]).isEqualByComparingTo("1.000");
    }

    @Test
    void staleVersionForeignProductAndFreshRevocationFailClosed() throws Exception {
        var actor = actor("inventory-adjustment-scope@example.invalid");
        var own = company("Synthetic Adjustment Owned", "55555555000159");
        var foreign = company("Synthetic Adjustment Foreign", "55555555000140");
        var access = grant(actor, own, CompanyPermission.INVENTORY_MANAGE);
        grant(actor, foreign, CompanyPermission.INVENTORY_MANAGE);

        UUID ownProduct = createProduct(actor, own, "OWN-1");
        UUID foreignProduct = createProduct(actor, foreign, "FOREIGN-1");
        UUID adjustment = createAdjustment(actor, own, inboundJson(
                ownProduct, "2026-04-01", "2.000", "1.0000", null));

        mvc.perform(put("/api/companies/{companyId}/inventory/adjustments/{adjustmentId}",
                        own.getId(), adjustment)
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(ownProduct, "2026-04-01", "3.000", "1.0000", 7L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_STALE_VERSION"));

        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", own.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(foreignProduct, "2026-04-01", "1.000", "1.0000", null)))
                .andExpect(status().isNotFound());

        jdbc.update(
                "DELETE FROM company_access_grant_permissions WHERE company_access_grant_id = ?",
                access.getId());

        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", own.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(ownProduct, "2026-04-02", "1.000", "1.0000", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void creatingNewAdjustmentForInactiveProductIsRejectedButHistoryRemainsReadable() throws Exception {
        var actor = actor("inventory-adjustment-inactive@example.invalid");
        var company = company("Synthetic Inactive Adjustment Company", "55555555000124");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "INACTIVE-1");

        createAdjustment(actor, company, inboundJson(
                productId, "2026-05-01", "2.000", "1.0000", null));

        Long productVersion = jdbc.queryForObject(
                "select version from inventory_products where id = ?",
                Long.class,
                productId);

        mvc.perform(post("/api/companies/{companyId}/inventory/products/{productId}/deactivate",
                        company.getId(), productId)
                        .param("expectedVersion", String.valueOf(productVersion))
                        .with(user(new UserAccountPrincipal(actor))).with(csrf()))
                .andExpect(status().isOk());

        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inboundJson(productId, "2026-05-02", "1.000", "1.0000", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ADJUSTMENT_INACTIVE_PRODUCT"));

        mvc.perform(get("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .param("productId", productId.toString())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void valuesBeyondColumnPrecisionAreValidationErrorsAndPersistNothing() throws Exception {
        var actor = actor("inventory-adjustment-overflow@example.invalid");
        var company = company("Synthetic Overflow Adjustment Company", "55555555000205");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "OVERFLOW-1");

        String[] invalid = {
                // quantity_delta NUMERIC(19,3): at most 16 integer digits.
                inboundJson(productId, "2026-06-01", "12345678901234567.000", "1.0000", null),
                outboundJson(productId, "2026-06-01", "12345678901234567890.000", null),
                countJson(productId, "2026-06-01", "12345678901234567.000", null),
                // unit_cost NUMERIC(19,4): at most 15 integer digits.
                inboundJson(productId, "2026-06-01", "1.000", "1234567890123456.0000", null),
        };
        for (String json : invalid) {
            mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                            .with(user(new UserAccountPrincipal(actor))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject(
                "select count(*) from inventory_adjustments where product_id = ?", Integer.class, productId))
                .isZero();

        // Exactly at the column limits is still accepted.
        createAdjustment(actor, company, inboundJson(
                productId, "2026-06-01", "9999999999999999.999", "999999999999999.9999", null));
    }

    @Test
    void costlessFirstInboundWithoutCurrentAverageIsRejected() throws Exception {
        var actor = actor("inventory-adjustment-no-average@example.invalid");
        var company = company("Synthetic No Average Company", "55555555000396");
        grant(actor, company, CompanyPermission.INVENTORY_MANAGE);
        UUID productId = createProduct(actor, company, "NO-AVG-1");

        for (String cost : new String[] {null, "0.0000"}) {
            mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                            .with(user(new UserAccountPrincipal(actor))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(inboundJson(productId, "2026-07-01", "2.000", cost, null)))
                    .andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject(
                "select count(*) from inventory_adjustments where product_id = ?", Integer.class, productId))
                .isZero();
    }

    @AfterEach
    void cleanupSyntheticInventoryFixtures() {
        jdbc.update("""
                delete from inventory_adjustments
                 where company_id in (select id from companies where cnpj like '55555555%')
                """);
        jdbc.update("""
                delete from inventory_products
                 where company_id in (select id from companies where cnpj like '55555555%')
                """);
        jdbc.update("""
                delete from company_access_grants
                 where company_id in (select id from companies where cnpj like '55555555%')
                """);
        jdbc.update("delete from companies where cnpj like '55555555%'");
        jdbc.update("delete from user_accounts where email like 'inventory-adjustment-%@example.invalid'");
    }

    private UUID createProduct(UserAccount actor, Company company, String sku) throws Exception {
        String body = mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku":"%s",
                                  "description":"Produto sintético",
                                  "unit":"UN",
                                  "salePrice":"10.00",
                                  "minimumQuantity":"1.000",
                                  "expectedVersion":null
                                }
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(extractId(body));
    }

    private UUID createAdjustment(UserAccount actor, Company company, String json) throws Exception {
        String body = mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(extractId(body));
    }

    private static String extractId(String body) {
        var matcher = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Inventory Adjustment User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(UserAccount actor, Company company, CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private static String inboundJson(UUID productId, String date, String quantity, String cost, Long version) {
        return """
                {
                  "productId":"%s",
                  "type":"INBOUND",
                  "adjustmentDate":"%s",
                  "quantity":"%s",
                  "countedQuantity":null,
                  "unitCost":%s,
                  "reason":"Entrada sintética",
                  "note":null,
                  "expectedVersion":%s
                }
                """.formatted(
                productId,
                date,
                quantity,
                cost == null ? "null" : "\"" + cost + "\"",
                version == null ? "null" : version);
    }

    private static String outboundJson(UUID productId, String date, String quantity, Long version) {
        return """
                {
                  "productId":"%s",
                  "type":"OUTBOUND",
                  "adjustmentDate":"%s",
                  "quantity":"%s",
                  "countedQuantity":null,
                  "unitCost":null,
                  "reason":"Saída sintética",
                  "note":null,
                  "expectedVersion":%s
                }
                """.formatted(productId, date, quantity, version == null ? "null" : version);
    }

    private static String countJson(UUID productId, String date, String counted, Long version) {
        return """
                {
                  "productId":"%s",
                  "type":"COUNT",
                  "adjustmentDate":"%s",
                  "quantity":null,
                  "countedQuantity":"%s",
                  "unitCost":null,
                  "reason":"Inventário sintético",
                  "note":null,
                  "expectedVersion":%s
                }
                """.formatted(productId, date, counted, version == null ? "null" : version);
    }
}
