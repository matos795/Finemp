package com.finemp.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Golden master do F22/F23 (#752): congela o algoritmo de calculate() anterior ao
 * trace e exige o mesmo Result (inclusive escala) em históricos sintéticos.
 */
class InventoryValuationCalculatorGoldenMasterTest {

    @Test
    void calculateKeepsTheExactLegacyResultForRandomHistories() {
        var random = new Random(752L);

        for (int run = 0; run < 2_000; run++) {
            var movements = randomHistory(random);
            assertThat(InventoryValuationCalculator.calculate(movements))
                    .as("run %d: %s", run, movements)
                    .isEqualTo(Legacy.calculate(movements));
        }
    }

    static List<InventoryValuationCalculator.Movement> randomHistory(Random random) {
        int size = random.nextInt(12);
        var movements = new ArrayList<InventoryValuationCalculator.Movement>(size);
        for (int index = 0; index < size; index++) {
            var date = LocalDate.of(2026, 1, 1).plusDays(random.nextInt(4));
            var quantity = BigDecimal.valueOf(random.nextInt(40_001) - 15_000, random.nextInt(4));
            BigDecimal cost = switch (random.nextInt(4)) {
                case 0 -> null;
                case 1 -> BigDecimal.ZERO;
                default -> BigDecimal.valueOf(random.nextInt(1_000_000) + 1, random.nextInt(5));
            };
            movements.add(new InventoryValuationCalculator.Movement(date, quantity, cost));
        }
        return List.copyOf(movements);
    }

    /** Cópia literal do calculate() anterior ao trace. Não alterar. */
    private static final class Legacy {

        private static final MathContext MC = MathContext.DECIMAL128;

        static InventoryValuationCalculator.Result calculate(List<InventoryValuationCalculator.Movement> movements) {
            if (movements == null) {
                throw new IllegalArgumentException("Movimento de estoque inválido.");
            }

            var ordered = new ArrayList<IndexedMovement>(movements.size());
            for (int index = 0; index < movements.size(); index++) {
                var movement = movements.get(index);
                if (movement == null || movement.date() == null || movement.quantity() == null || movement.quantity().scale() > 3 || movement.unitCost() != null && movement.unitCost().signum() < 0) throw new IllegalArgumentException("Movimento de estoque inválido.");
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

            for (var indexed : ordered) {
                var movement = indexed.movement();
                var delta = movement.quantity();

                if (delta.signum() > 0) {
                    var priorNonNegativeQuantity = quantity.max(BigDecimal.ZERO);
                    var receiptUnitCost = movement.unitCost() == null
                            || movement.unitCost().signum() == 0
                            ? averageUnitCost
                            : movement.unitCost();
                    var valuationBase = priorNonNegativeQuantity.add(delta);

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
            }

            BigDecimal inventoryValue = quantity.max(BigDecimal.ZERO)
                    .multiply(averageUnitCost, MC);

            return new InventoryValuationCalculator.Result(
                    quantity,
                    inventoryValue,
                    averageUnitCost,
                    minimumQuantity);
        }

        private record IndexedMovement(int index, InventoryValuationCalculator.Movement movement) {
        }
    }
}
