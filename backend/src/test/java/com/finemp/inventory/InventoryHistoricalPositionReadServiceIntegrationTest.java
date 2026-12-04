package com.finemp.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.finemp.TestcontainersConfiguration;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class InventoryHistoricalPositionReadServiceIntegrationTest {

    @Autowired InventoryHistoricalPositionReadService positions;
    @Autowired CompanyRepository companies;
    @Autowired JdbcTemplate jdbc;

    @Test
    void rebuildsKnownValueAtDateAndSeparatesPositiveStockWithoutCost() {
        var owner = companies.saveAndFlush(
                new Company("Synthetic Inventory Position", "47474747000147"));
        var other = companies.saveAndFlush(
                new Company("Synthetic Inventory Foreign", "48484848000148"));

        UUID valued = product(owner, "Valorado");
        adjustment(owner, valued, "2026-01-10", "INBOUND", "10.000", "5.0000");
        adjustment(owner, valued, "2026-02-10", "OUTBOUND", "-2.000", null);
        // Movimento futuro não entra na posição de fevereiro.
        adjustment(owner, valued, "2026-03-01", "INBOUND", "100.000", "99.0000");

        UUID unvalued = product(owner, "Sem custo");
        adjustment(owner, unvalued, "2026-01-15", "COUNT", "3.000", null);

        UUID zero = product(owner, "Zerado");
        adjustment(owner, zero, "2026-01-05", "INBOUND", "1.000", "7.0000");
        adjustment(owner, zero, "2026-01-06", "OUTBOUND", "-1.000", null);

        UUID foreign = product(other, "Estrangeiro");
        adjustment(other, foreign, "2026-01-01", "INBOUND", "999.000", "999.0000");

        var position = positions.read(
                owner.getId(),
                java.time.LocalDate.of(2026, 2, 28));

        assertThat(position.knownValue()).isEqualByComparingTo("40.00");
        assertThat(position.valuedProducts()).isEqualTo(1);
        assertThat(position.unvaluedProducts()).isEqualTo(1);
        assertThat(position.coverage()).containsExactly("MANUAL_ADJUSTMENTS");
    }

    @Test
    void reportsNegativeProductsUsingTheSameHistoricalValuation() {
        var owner = companies.saveAndFlush(
                new Company("Synthetic Inventory Negative", "50505050000150"));
        var other = companies.saveAndFlush(
                new Company("Synthetic Inventory Negative Foreign", "51515151000151"));

        UUID negative = product(owner, "Negativo");
        adjustment(owner, negative, "2026-01-01", "INBOUND", "1.000", "10.0000");
        adjustment(owner, negative, "2026-01-02", "OUTBOUND", "-2.000", null);

        UUID zero = product(owner, "Zero");
        adjustment(owner, zero, "2026-01-01", "INBOUND", "1.000", "10.0000");
        adjustment(owner, zero, "2026-01-02", "OUTBOUND", "-1.000", null);

        UUID futureNegative = product(owner, "Negativo futuro");
        adjustment(owner, futureNegative, "2026-03-01", "OUTBOUND", "-1.000", null);

        UUID foreign = product(other, "Estrangeiro negativo");
        adjustment(other, foreign, "2026-01-01", "OUTBOUND", "-9.000", null);

        var result = positions.negativeProducts(
                owner.getId(),
                java.time.LocalDate.of(2026, 2, 28),
                50);

        assertThat(result.count()).isEqualTo(1);
        assertThat(result.productIds()).containsExactly(negative);
        assertThat(result.coverage()).containsExactly("MANUAL_ADJUSTMENTS");
    }

    @Test
    void closesWeightedValuationToCentsOnlyAtReportingBoundary() {
        var owner = companies.saveAndFlush(
                new Company("Synthetic Inventory Rounding", "49494949000149"));
        UUID product = product(owner, "Média fracionária");

        adjustment(owner, product, "2026-01-01", "INBOUND", "1.000", "1.0000");
        adjustment(owner, product, "2026-01-02", "INBOUND", "2.000", "2.0000");

        var position = positions.read(
                owner.getId(),
                java.time.LocalDate.of(2026, 1, 31));

        assertThat(position.knownValue()).isEqualByComparingTo("5.00");
        assertThat(position.unvaluedProducts()).isZero();
    }

    private UUID product(Company company, String description) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO inventory_products (
                    id, company_id, sku, description, unit, sale_price,
                    minimum_quantity, active, version, created_at, updated_at
                ) VALUES (?, ?, NULL, ?, 'UN', 0.00, 0.000, TRUE, 0, now(), now())
                """,
                id,
                company.getId(),
                description);
        return id;
    }

    private void adjustment(
            Company company,
            UUID productId,
            String date,
            String type,
            String quantity,
            String unitCost) {
        jdbc.update("""
                INSERT INTO inventory_adjustments (
                    id, company_id, product_id, adjustment_date, type,
                    quantity_delta, unit_cost, reason, version, created_at, updated_at
                ) VALUES (?, ?, ?, ?::date, ?, ?::numeric, ?::numeric,
                          'Synthetic position', 0, now(), now())
                """,
                UUID.randomUUID(),
                company.getId(),
                productId,
                date,
                type,
                quantity,
                unitCost);
    }
}
