package com.finemp.inventory;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Trace F22/F23 por movimento (#752): mesmo processamento de calculate(). */
class InventoryValuationTraceTest {

    @Test
    void sameDayInboundIsTracedBeforeOutboundAndKeepsOriginalIndex() {
        var outbound = movement("2026-01-01", "-5", null);
        var inbound = movement("2026-01-01", "10", "10");

        var trace = InventoryValuationCalculator.trace(List.of(outbound, inbound));

        assertThat(trace.steps()).extracting(InventoryValuationCalculator.Step::originalIndex)
                .containsExactly(1, 0);
        assertThat(trace.steps().get(0).movement()).isSameAs(inbound);
        assertThat(trace.steps().get(1).movement()).isSameAs(outbound);
        assertThat(trace.steps().get(0).quantityAfter()).isEqualByComparingTo("10");
        assertThat(trace.steps().get(1).quantityAfter()).isEqualByComparingTo("5");
    }

    @Test
    void stepsExposeAppliedCostQuantityAndAverageAfterEachMovement() {
        var trace = InventoryValuationCalculator.trace(List.of(
                movement("2026-01-01", "10", "10"),
                movement("2026-01-02", "10", "20"),
                movement("2026-01-03", "-5", null),
                movement("2026-01-04", "5", null),
                movement("2026-01-05", "5", "0")));

        var steps = trace.steps();
        assertStep(steps.get(0), "10", "10", "10");
        assertStep(steps.get(1), "20", "20", "15");
        // Saída: custo aplicado é a média vigente; a média não muda.
        assertStep(steps.get(2), "15", "15", "15");
        // Entrada sem custo e com custo zero usam a média vigente e a expõem como custo aplicado.
        assertStep(steps.get(3), "15", "20", "15");
        assertStep(steps.get(4), "15", "25", "15");
    }

    @Test
    void outboundBeforeAnyCostHasZeroAppliedCostAndNegativeBalanceIsVisible() {
        var trace = InventoryValuationCalculator.trace(List.of(
                movement("2026-01-01", "-5", null),
                movement("2026-01-02", "10", "10")));

        assertStep(trace.steps().get(0), "0", "-5", "0");
        assertStep(trace.steps().get(1), "10", "5", "10");
        assertThat(trace.result().minimumQuantity()).isEqualByComparingTo("-5");
    }

    @Test
    void lastStepMatchesTheFinalResultAndResultMatchesCalculate() {
        var random = new Random(7521L);

        for (int run = 0; run < 500; run++) {
            var movements = InventoryValuationCalculatorGoldenMasterTest.randomHistory(random);
            var trace = InventoryValuationCalculator.trace(movements);

            assertThat(trace.result()).isEqualTo(InventoryValuationCalculator.calculate(movements));
            assertThat(trace.steps()).hasSize(movements.size());
            assertThat(trace.steps()).extracting(InventoryValuationCalculator.Step::originalIndex)
                    .containsExactlyInAnyOrderElementsOf(
                            java.util.stream.IntStream.range(0, movements.size()).boxed().toList());

            BigDecimal running = BigDecimal.ZERO;
            for (var step : trace.steps()) {
                assertThat(step.movement()).isSameAs(movements.get(step.originalIndex()));
                running = running.add(step.movement().quantity());
                assertThat(step.quantityAfter()).isEqualByComparingTo(running);
            }
            if (!trace.steps().isEmpty()) {
                var last = trace.steps().getLast();
                assertThat(last.quantityAfter()).isEqualTo(trace.result().quantity());
                assertThat(last.averageUnitCostAfter()).isEqualTo(trace.result().averageUnitCost());
            }
        }
    }

    @Test
    void traceDoesNotMutateInputAndStepsAreImmutable() {
        var movements = new ArrayList<>(List.of(
                movement("2026-01-02", "-1", null),
                movement("2026-01-01", "3", "2")));
        var copy = List.copyOf(movements);

        var trace = InventoryValuationCalculator.trace(movements);

        assertThat(movements).containsExactlyElementsOf(copy);
        assertThatThrownBy(() -> trace.steps().add(trace.steps().getFirst()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void emptyHistoryHasNoStepsAndZeroResult() {
        var trace = InventoryValuationCalculator.trace(List.of());

        assertThat(trace.steps()).isEmpty();
        assertThat(trace.result()).isEqualTo(InventoryValuationCalculator.calculate(List.of()));
    }

    @Test
    void traceRejectsTheSameInvalidMovementsAsCalculate() {
        assertThatThrownBy(() -> InventoryValuationCalculator.trace(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> InventoryValuationCalculator.trace(List.of(movement("2026-01-01", "1.0001", "1"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> InventoryValuationCalculator.trace(List.of(movement("2026-01-01", "1", "-1"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void assertStep(
            InventoryValuationCalculator.Step step,
            String appliedUnitCost,
            String quantityAfter,
            String averageUnitCostAfter) {
        assertThat(step.appliedUnitCost()).isEqualByComparingTo(appliedUnitCost);
        assertThat(step.quantityAfter()).isEqualByComparingTo(quantityAfter);
        assertThat(step.averageUnitCostAfter()).isEqualByComparingTo(averageUnitCostAfter);
    }

    private static InventoryValuationCalculator.Movement movement(String date, String quantity, String unitCost) {
        return new InventoryValuationCalculator.Movement(
                LocalDate.parse(date),
                new BigDecimal(quantity),
                unitCost == null ? null : new BigDecimal(unitCost));
    }
}
