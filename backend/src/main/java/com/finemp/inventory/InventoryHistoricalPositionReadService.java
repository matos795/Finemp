package com.finemp.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posição histórica de estoque conhecida pelo FINEMP.
 *
 * <p>Hoje a cobertura é deliberadamente parcial: somente {@link InventoryAdjustment}.
 * Este serviço não autoriza usuário nem expõe HTTP; relatórios consumidores autorizam
 * sua própria capability.</p>
 */
@Service
@Transactional(readOnly = true)
public class InventoryHistoricalPositionReadService {

    public static final List<String> COVERAGE = List.of("MANUAL_ADJUSTMENTS");

    private final InventoryAdjustmentRepository adjustments;

    public InventoryHistoricalPositionReadService(
            InventoryAdjustmentRepository adjustments) {
        this.adjustments = adjustments;
    }

    public Position read(UUID companyId, LocalDate asOf) {
        if (companyId == null || asOf == null) {
            throw new IllegalArgumentException("Posição histórica de estoque inválida.");
        }

        var byProduct = new LinkedHashMap<UUID, List<InventoryAdjustment>>();
        for (var adjustment : adjustments.findKardexHistory(companyId, null)) {
            if (adjustment.getAdjustmentDate().isAfter(asOf)) continue;
            byProduct.computeIfAbsent(
                            adjustment.getProduct().getId(),
                            ignored -> new ArrayList<>())
                    .add(adjustment);
        }

        BigDecimal knownValue = BigDecimal.ZERO;
        long valuedProducts = 0;
        long unvaluedProducts = 0;

        for (var history : byProduct.values()) {
            var result = InventoryValuationCalculator.calculate(
                    history.stream()
                            .map(item -> new InventoryValuationCalculator.Movement(
                                    item.getAdjustmentDate(),
                                    item.getQuantityDelta(),
                                    item.getUnitCost()))
                            .toList());

            if (result.quantity().signum() <= 0) {
                continue;
            }

            if (result.averageUnitCost().signum() <= 0) {
                unvaluedProducts++;
                continue;
            }

            knownValue = knownValue.add(result.inventoryValue());
            valuedProducts++;
        }

        return new Position(
                money(knownValue),
                valuedProducts,
                unvaluedProducts,
                COVERAGE);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public record Position(
            BigDecimal knownValue,
            long valuedProducts,
            long unvaluedProducts,
            List<String> coverage) {
        public Position {
            coverage = List.copyOf(coverage);
        }
    }
}
