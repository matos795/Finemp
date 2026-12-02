package com.finemp.inventory;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class InventoryValuationCalculatorTest {

    @Test
    void weightedAverageValuesOutflowAtTheCurrentAverageCost() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "10", "10"),
                movement("2026-01-02", "10", "20"),
                movement("2026-01-03", "-5", "25")));

        assertThat(result.quantity()).isEqualByComparingTo("15");
        assertThat(result.inventoryValue()).isEqualByComparingTo("225");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("15");
        assertThat(result.minimumQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void sameDayInputIsProcessedBeforeOutputEvenWhenReceivedAfterIt() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "-5", "20"),
                movement("2026-01-01", "10", "10")));

        assertThat(result.quantity()).isEqualByComparingTo("5");
        assertThat(result.minimumQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void negativeHistoryKeepsTheMinimumObservedQuantity() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "-5", "20"),
                movement("2026-01-02", "10", "10")));

        assertThat(result.quantity()).isEqualByComparingTo("5");
        assertThat(result.inventoryValue()).isEqualByComparingTo("50");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("10");
        assertThat(result.minimumQuantity()).isEqualByComparingTo("-5");
    }

    @Test
    void zeroCostReceiptReusesTheCurrentAverage() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "10", "10"),
                movement("2026-01-02", "10", "0")));

        assertThat(result.quantity()).isEqualByComparingTo("20");
        assertThat(result.inventoryValue()).isEqualByComparingTo("200");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("10");
    }

    @Test
    void missingCostReceiptAlsoReusesTheCurrentAverage() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "10", "10"),
                new InventoryValuationCalculator.Movement(
                        LocalDate.of(2026, 1, 2), new BigDecimal("5"), null)));

        assertThat(result.inventoryValue()).isEqualByComparingTo("150");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("10");
    }

    @Test
    void outflowBelowZeroKeepsValuationAtZeroAndPreservesAverage() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "2", "10"),
                movement("2026-01-02", "-5", "999")));

        assertThat(result.quantity()).isEqualByComparingTo("-3");
        assertThat(result.inventoryValue()).isEqualByComparingTo("0");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("10");
        assertThat(result.minimumQuantity()).isEqualByComparingTo("-3");
    }

    @Test
    void zeroQuantityDoesNotRequireAUnitCostOrChangeTheBalance() {
        var result = InventoryValuationCalculator.calculate(List.of(
                new InventoryValuationCalculator.Movement(
                        LocalDate.of(2026, 1, 1), BigDecimal.ZERO, null),
                movement("2026-01-02", "2.500", "4.00")));

        assertThat(result.quantity()).isEqualByComparingTo("2.500");
        assertThat(result.inventoryValue()).isEqualByComparingTo("10.00000");
        assertThat(result.minimumQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void zeroFinalQuantityAlsoZerosInventoryValue() {
        var result = InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "1", "1"),
                movement("2026-01-01", "2", "0"),
                movement("2026-01-02", "-3", "99")));

        assertThat(result.quantity()).isEqualByComparingTo("0");
        assertThat(result.inventoryValue()).isEqualByComparingTo("0");
        assertThat(result.averageUnitCost()).isEqualByComparingTo("0");
    }

    @Test
    void inputRequiresANonNegativeUnitCost() {
        assertThatThrownBy(() -> InventoryValuationCalculator.calculate(List.of(
                movement("2026-01-01", "1", "-0.01"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Movimento de estoque inválido.");

    }

    private static InventoryValuationCalculator.Movement movement(
            String date,
            String quantity,
            String unitCost) {
        return new InventoryValuationCalculator.Movement(
                LocalDate.parse(date),
                new BigDecimal(quantity),
                new BigDecimal(unitCost));
    }
}
