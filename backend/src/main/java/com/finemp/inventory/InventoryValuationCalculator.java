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
                .thenComparingInt(item -> priority(item.movement().quantity()))
                .thenComparingInt(IndexedMovement::index));

        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal inventoryValue = BigDecimal.ZERO;
        BigDecimal minimumQuantity = BigDecimal.ZERO;

        for (var indexed : ordered) {
            var movement = indexed.movement();
            var delta = movement.quantity();

            if (delta.signum() > 0) {
                inventoryValue = inventoryValue.add(
                        delta.multiply(movement.unitCost(), MC),
                        MC);
                quantity = quantity.add(delta);
            } else if (delta.signum() < 0) {
                var average = quantity.signum() > 0
                        ? inventoryValue.divide(quantity, MC)
                        : BigDecimal.ZERO;
                inventoryValue = inventoryValue.add(
                        delta.abs().multiply(average, MC).negate(),
                        MC);
                quantity = quantity.add(delta);
                if (quantity.signum() == 0) {
                    inventoryValue = BigDecimal.ZERO;
                }
            }

            if (quantity.compareTo(minimumQuantity) < 0) {
                minimumQuantity = quantity;
            }
        }

        BigDecimal averageUnitCost = quantity.signum() > 0
                ? inventoryValue.divide(quantity, MC)
                : BigDecimal.ZERO;

        return new Result(
                quantity,
                inventoryValue,
                averageUnitCost,
                minimumQuantity);
    }

    private static int priority(BigDecimal quantity) {
        return quantity.signum() >= 0 ? 0 : 1;
    }

    private static void validate(Movement movement) {
        if (movement == null
                || movement.date() == null
                || movement.quantity() == null
                || movement.quantity().scale() > 3
                || movement.quantity().signum() > 0
                    && (movement.unitCost() == null
                        || movement.unitCost().signum() < 0)) {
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

    private record IndexedMovement(
            int index,
            Movement movement) {
    }
}
