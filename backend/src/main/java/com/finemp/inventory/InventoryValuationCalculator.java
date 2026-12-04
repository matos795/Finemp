package com.finemp.inventory;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure inventory valuation port for the homologated estProcessar core.
 *
 * <p>Persistence and negative-stock rejection belong to the command layer.
 * This calculator only rebuilds the running quantity/value history.</p>
 */
public final class InventoryValuationCalculator {

    private static final MathContext MC = MathContext.DECIMAL128;

    private InventoryValuationCalculator() {
    }

    public static Result calculate(List<Movement> movements) {
        return trace(movements).result();
    }

    /**
     * Same F22/F23 processing as {@link #calculate(List)}, exposing the state after
     * each movement in the canonical order (date, then inflows before outflows on the
     * same day, then original position). {@link Step#originalIndex()} points back to
     * the position in {@code movements}, which is never mutated.
     */
    public static TraceResult trace(List<Movement> movements) {
        if (movements == null) {
            throw invalid();
        }

        var ordered = new ArrayList<IndexedMovement>(movements.size());
        for (int index = 0; index < movements.size(); index++) {
            var movement = movements.get(index);
            validate(movement);
            ordered.add(new IndexedMovement(index, movement));
        }

        ordered.sort(Comparator
                .comparing((IndexedMovement item) -> item.movement().date())
                .thenComparing(
                        item -> item.movement().quantity(),
                        Comparator.reverseOrder())
                .thenComparingInt(IndexedMovement::index));

        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal averageUnitCost = BigDecimal.ZERO;
        BigDecimal minimumQuantity = BigDecimal.ZERO;
        var steps = new ArrayList<Step>(ordered.size());

        for (var indexed : ordered) {
            var movement = indexed.movement();
            var delta = movement.quantity();
            // Outflows (and zero-quantity rows) are valued at the current average.
            BigDecimal appliedUnitCost = averageUnitCost;

            if (delta.signum() > 0) {
                var priorNonNegativeQuantity = quantity.max(BigDecimal.ZERO);
                var receiptUnitCost = movement.unitCost() == null
                        || movement.unitCost().signum() == 0
                        ? averageUnitCost
                        : movement.unitCost();
                var valuationBase = priorNonNegativeQuantity.add(delta);
                appliedUnitCost = receiptUnitCost;

                averageUnitCost = valuationBase.signum() == 0
                        ? BigDecimal.ZERO
                        : priorNonNegativeQuantity
                                .multiply(averageUnitCost, MC)
                                .add(delta.multiply(receiptUnitCost, MC), MC)
                                .divide(valuationBase, MC);
            }

            quantity = quantity.add(delta);

            if (quantity.compareTo(minimumQuantity) < 0) {
                minimumQuantity = quantity;
            }

            steps.add(new Step(
                    indexed.index(),
                    movement,
                    appliedUnitCost,
                    quantity,
                    averageUnitCost));
        }

        BigDecimal inventoryValue = quantity.max(BigDecimal.ZERO)
                .multiply(averageUnitCost, MC);

        return new TraceResult(
                List.copyOf(steps),
                new Result(
                        quantity,
                        inventoryValue,
                        averageUnitCost,
                        minimumQuantity));
    }

    private static void validate(Movement movement) {
        if (movement == null
                || movement.date() == null
                || movement.quantity() == null
                || movement.quantity().scale() > 3
                || movement.unitCost() != null
                    && movement.unitCost().signum() < 0) {
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Movimento de estoque inválido.");
    }

    public record Movement(
            LocalDate date,
            BigDecimal quantity,
            BigDecimal unitCost) {
    }

    public record Result(
            BigDecimal quantity,
            BigDecimal inventoryValue,
            BigDecimal averageUnitCost,
            BigDecimal minimumQuantity) {
    }

    /**
     * State right after one movement.
     *
     * @param originalIndex position of {@code movement} in the list given to {@link #trace(List)}
     * @param appliedUnitCost receipt cost for inflows (informed, or the current average when
     *                        missing/zero); current average for outflows
     */
    public record Step(
            int originalIndex,
            Movement movement,
            BigDecimal appliedUnitCost,
            BigDecimal quantityAfter,
            BigDecimal averageUnitCostAfter) {
    }

    public record TraceResult(
            List<Step> steps,
            Result result) {
    }

    private record IndexedMovement(
            int index,
            Movement movement) {
    }
}
