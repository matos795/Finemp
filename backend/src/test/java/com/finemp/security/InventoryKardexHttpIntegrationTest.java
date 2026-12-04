package com.finemp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.util.ArrayList;
import java.util.List;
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

/** Kardex parcial de ajustes manuais (#751): saldo/custo derivados no backend. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryKardexHttpIntegrationTest {

    private static final String KARDEX = "/api/companies/{companyId}/inventory/kardex";

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void inboundOutboundAndCountProduceBalanceAndAverageInTheBackend() throws Exception {
        var manager = actor("inventory-kardex-sequence@example.invalid");
        var company = company("Synthetic Kardex Sequence", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        UUID product = createProduct(manager, company, "KDX-1");

        adjust(manager, company, inbound(product, "2026-02-01", "10", "10"));
        adjust(manager, company, inbound(product, "2026-02-02", "10", "20"));
        adjust(manager, company, outbound(product, "2026-02-03", "5"));
        adjust(manager, company, count(product, "2026-02-04", "12"));
        adjust(manager, company, inbound(product, "2026-02-05", "3", null));

        JsonNode body = kardex(manager, company, "productId", product.toString());

        assertThat(body.get("partial").asBoolean()).isTrue();
        assertThat(body.get("coverage").toString()).isEqualTo("[\"MANUAL_ADJUSTMENTS\"]");
        assertThat(body.get("totalItems").asLong()).isEqualTo(5);

        var items = body.get("items");
        assertRow(items.get(0), "2026-02-05", "INBOUND", "3.000", null, "15.000", "15.0000", "15.0000");
        assertRow(items.get(1), "2026-02-04", "COUNT", null, "3.000", "12.000", "15.0000", "15.0000");
        assertRow(items.get(2), "2026-02-03", "OUTBOUND", null, "5.000", "15.000", "15.0000", "15.0000");
        assertRow(items.get(3), "2026-02-02", "INBOUND", "10.000", null, "20.000", "20.0000", "15.0000");
        assertRow(items.get(4), "2026-02-01", "INBOUND", "10.000", null, "10.000", "10.0000", "10.0000");

        var first = items.get(0);
        assertThat(first.get("productId").asString()).isEqualTo(product.toString());
        assertThat(first.get("sku").asString()).isEqualTo("KDX-1");
        assertThat(first.get("description").asString()).isEqualTo("Produto sintético");
        assertThat(first.get("unit").asString()).isEqualTo("UN");
        assertThat(first.get("origin").asString()).isEqualTo("MANUAL_ADJUSTMENT");
        assertThat(first.get("reason").asString()).isEqualTo("Movimento sintético");
        assertThat(first.get("version").asLong()).isZero();
        assertThat(first.hasNonNull("movementId")).isTrue();

        var summary = body.get("summary");
        assertThat(summary.get("currentBalance").asString()).isEqualTo("15.000");
        assertThat(summary.get("currentAverageCost").asString()).isEqualTo("15.0000");
        assertThat(summary.get("filteredInboundQuantity").asString()).isEqualTo("23.000");
        assertThat(summary.get("filteredOutboundQuantity").asString()).isEqualTo("8.000");
    }

    @Test
    void periodFilterKeepsHistoricalBalanceAndSummarizesOnlyFilteredRows() throws Exception {
        var manager = actor("inventory-kardex-filter@example.invalid");
        var company = company("Synthetic Kardex Filter", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        UUID product = createProduct(manager, company, "KDX-F");

        adjust(manager, company, inbound(product, "2026-02-01", "10", "10"));
        adjust(manager, company, inbound(product, "2026-02-02", "10", "20"));
        adjust(manager, company, outbound(product, "2026-02-03", "5"));
        adjust(manager, company, count(product, "2026-02-04", "12"));

        JsonNode body = kardex(manager, company,
                "productId", product.toString(), "from", "2026-02-03", "to", "2026-02-04");

        assertThat(body.get("totalItems").asLong()).isEqualTo(2);
        assertThat(body.get("items").get(0).get("balanceAfter").asString()).isEqualTo("12.000");
        assertThat(body.get("items").get(1).get("balanceAfter").asString()).isEqualTo("15.000");
        assertThat(body.get("summary").get("filteredInboundQuantity").asString()).isEqualTo("0.000");
        assertThat(body.get("summary").get("filteredOutboundQuantity").asString()).isEqualTo("8.000");
        assertThat(body.get("summary").get("currentBalance").asString()).isEqualTo("12.000");
    }

    @Test
    void sameDayMovementsFollowTheValuationOrderAndShowLatestStateFirst() throws Exception {
        var manager = actor("inventory-kardex-sameday@example.invalid");
        var company = company("Synthetic Kardex Same Day", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        UUID product = createProduct(manager, company, "KDX-D");

        adjust(manager, company, inbound(product, "2026-03-01", "10", "5"));
        adjust(manager, company, outbound(product, "2026-03-02", "8"));
        adjust(manager, company, inbound(product, "2026-03-02", "5", "8"));

        var items = kardex(manager, company, "productId", product.toString()).get("items");

        // F22/F23: no mesmo dia a entrada é valorada antes da saída; a linha do topo é o estado final do dia.
        assertRow(items.get(0), "2026-03-02", "OUTBOUND", null, "8.000", "7.000", "6.0000", "6.0000");
        assertRow(items.get(1), "2026-03-02", "INBOUND", "5.000", null, "15.000", "8.0000", "6.0000");
        assertRow(items.get(2), "2026-03-01", "INBOUND", "10.000", null, "10.000", "5.0000", "5.0000");
    }

    @Test
    void exactDecimalsAndPresentationScaleOfTheAverage() throws Exception {
        var manager = actor("inventory-kardex-decimal@example.invalid");
        var company = company("Synthetic Kardex Decimal", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        UUID product = createProduct(manager, company, "KDX-X");

        adjust(manager, company, inbound(product, "2026-04-01", "1.125", "1.2345"));
        adjust(manager, company, inbound(product, "2026-04-02", "2", "2"));

        var items = kardex(manager, company, "productId", product.toString()).get("items");
        assertRow(items.get(1), "2026-04-01", "INBOUND", "1.125", null, "1.125", "1.2345", "1.2345");
        // (1.125 × 1.2345 + 2 × 2) / 3.125 = 1.72442 → 4 casas (HALF_UP, apresentação)
        assertRow(items.get(0), "2026-04-02", "INBOUND", "2.000", null, "3.125", "2.0000", "1.7244");
    }

    @Test
    void paginationIsDeterministicAndCoversEveryRowOnce() throws Exception {
        var manager = actor("inventory-kardex-page@example.invalid");
        var company = company("Synthetic Kardex Page", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);
        UUID first = createProduct(manager, company, "KDX-P1");
        UUID second = createProduct(manager, company, "KDX-P2");

        adjust(manager, company, inbound(first, "2026-05-01", "5", "1"));
        adjust(manager, company, inbound(second, "2026-05-01", "5", "1"));
        adjust(manager, company, outbound(first, "2026-05-01", "1"));
        adjust(manager, company, outbound(second, "2026-05-02", "2"));
        adjust(manager, company, inbound(first, "2026-05-03", "1", "1"));

        var all = kardex(manager, company, "size", "100");
        assertThat(all.get("summary").isNull()).isTrue();
        List<String> expected = ids(all.get("items"));
        assertThat(expected).hasSize(5).doesNotHaveDuplicates();

        var paged = new ArrayList<String>();
        for (int page = 0; page < 3; page++) {
            var body = kardex(manager, company, "size", "2", "page", String.valueOf(page));
            assertThat(body.get("totalItems").asLong()).isEqualTo(5);
            assertThat(body.get("totalPages").asInt()).isEqualTo(3);
            paged.addAll(ids(body.get("items")));
        }
        assertThat(paged).containsExactlyElementsOf(expected);
        assertThat(ids(kardex(manager, company, "size", "100").get("items"))).containsExactlyElementsOf(expected);

        var dates = new ArrayList<String>();
        all.get("items").forEach(item -> dates.add(item.get("date").asString()));
        assertThat(dates).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    void companyIsolationViewerReadAndFreshRevocation() throws Exception {
        var viewer = actor("inventory-kardex-viewer@example.invalid");
        var manager = actor("inventory-kardex-owner@example.invalid");
        var owned = company("Synthetic Kardex Owned", "38383838000184");
        var foreign = company("Synthetic Kardex Foreign", "38383838000265");
        var viewAccess = grant(viewer, owned, CompanyPermission.INVENTORY_VIEW);
        grant(manager, owned, CompanyPermission.INVENTORY_MANAGE);
        grant(manager, foreign, CompanyPermission.INVENTORY_MANAGE);

        UUID ownedProduct = createProduct(manager, owned, "KDX-O");
        UUID foreignProduct = createProduct(manager, foreign, "KDX-F");
        adjust(manager, owned, inbound(ownedProduct, "2026-06-01", "1", "1"));
        adjust(manager, foreign, inbound(foreignProduct, "2026-06-01", "1", "1"));

        var visible = kardex(viewer, owned, "size", "100");
        assertThat(visible.get("items").toString())
                .contains(ownedProduct.toString())
                .doesNotContain(foreignProduct.toString());

        mvc.perform(get(KARDEX, owned.getId())
                        .param("productId", foreignProduct.toString())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isNotFound());
        mvc.perform(get(KARDEX, foreign.getId()).with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isForbidden());

        jdbc.update(
                "DELETE FROM company_access_grant_permissions WHERE company_access_grant_id = ?",
                viewAccess.getId());
        mvc.perform(get(KARDEX, owned.getId()).with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        var manager = actor("inventory-kardex-invalid@example.invalid");
        var company = company("Synthetic Kardex Invalid", "38383838000184");
        grant(manager, company, CompanyPermission.INVENTORY_MANAGE);

        String[][] invalid = {
                {"size", "0"},
                {"size", "101"},
                {"page", "-1"},
                {"origin", "NFE"},
                {"from", "2026-02-02", "to", "2026-02-01"},
                {"from", "02/02/2026"},
        };
        for (var params : invalid) {
            var request = get(KARDEX, company.getId()).with(user(new UserAccountPrincipal(manager)));
            for (int index = 0; index < params.length; index += 2) {
                request = request.param(params[index], params[index + 1]);
            }
            mvc.perform(request).andExpect(status().isBadRequest());
        }

        mvc.perform(get(KARDEX, company.getId())
                        .param("origin", "MANUAL_ADJUSTMENT")
                        .with(user(new UserAccountPrincipal(manager))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @AfterEach
    void cleanupSyntheticInventoryFixtures() {
        jdbc.update("""
                delete from inventory_adjustments
                 where company_id in (select id from companies where cnpj like '38383838%')
                """);
        jdbc.update("""
                delete from inventory_products
                 where company_id in (select id from companies where cnpj like '38383838%')
                """);
        jdbc.update("""
                delete from company_access_grants
                 where company_id in (select id from companies where cnpj like '38383838%')
                """);
        jdbc.update("delete from companies where cnpj like '38383838%'");
        jdbc.update("delete from user_accounts where email like 'inventory-kardex-%@example.invalid'");
    }

    private static void assertRow(
            JsonNode row,
            String date,
            String type,
            String quantityIn,
            String quantityOut,
            String balanceAfter,
            String unitCostApplied,
            String averageCostAfter) {
        assertThat(row.get("date").asString()).isEqualTo(date);
        assertThat(row.get("adjustmentType").asString()).isEqualTo(type);
        assertThat(text(row, "quantityIn")).isEqualTo(quantityIn);
        assertThat(text(row, "quantityOut")).isEqualTo(quantityOut);
        assertThat(row.get("balanceAfter").asString()).isEqualTo(balanceAfter);
        assertThat(row.get("unitCostApplied").asString()).isEqualTo(unitCostApplied);
        assertThat(row.get("averageCostAfter").asString()).isEqualTo(averageCostAfter);
    }

    private static String text(JsonNode row, String field) {
        return row.get(field) == null || row.get(field).isNull() ? null : row.get(field).asString();
    }

    private static List<String> ids(JsonNode items) {
        var ids = new ArrayList<String>();
        items.forEach(item -> ids.add(item.get("movementId").asString()));
        return ids;
    }

    private JsonNode kardex(UserAccount actor, Company company, String... params) throws Exception {
        var request = get(KARDEX, company.getId()).with(user(new UserAccountPrincipal(actor)));
        for (int index = 0; index < params.length; index += 2) {
            request = request.param(params[index], params[index + 1]);
        }
        String body = mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Kardex User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(UserAccount actor, Company company, CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private UUID createProduct(UserAccount actor, Company company, String sku) throws Exception {
        String body = mvc.perform(post("/api/companies/{companyId}/inventory/products", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","description":"Produto sintético","unit":"UN",
                                 "salePrice":"10.00","minimumQuantity":"1.000","expectedVersion":null}
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(body).get("id").asString());
    }

    private void adjust(UserAccount actor, Company company, String body) throws Exception {
        mvc.perform(post("/api/companies/{companyId}/inventory/adjustments", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    private static String inbound(UUID product, String date, String quantity, String cost) {
        return adjustment(product, "INBOUND", date, "\"" + quantity + "\"", "null",
                cost == null ? "null" : "\"" + cost + "\"");
    }

    private static String outbound(UUID product, String date, String quantity) {
        return adjustment(product, "OUTBOUND", date, "\"" + quantity + "\"", "null", "null");
    }

    private static String count(UUID product, String date, String counted) {
        return adjustment(product, "COUNT", date, "null", "\"" + counted + "\"", "null");
    }

    private static String adjustment(
            UUID product, String type, String date, String quantity, String counted, String cost) {
        return """
                {"productId":"%s","type":"%s","adjustmentDate":"%s","quantity":%s,
                 "countedQuantity":%s,"unitCost":%s,"reason":"Movimento sintético",
                 "note":null,"expectedVersion":null}
                """.formatted(product, type, date, quantity, counted, cost);
    }
}
