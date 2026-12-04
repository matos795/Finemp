package com.finemp.inventory;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Leitura derivada do Kardex (#751). Explicitamente parcial: a cobertura atual são
 * só os ajustes manuais; itens de lançamentos e NF-e ainda não integram estoque.
 * Decimais como texto exato: quantidades com 3 casas, custos com 4.
 */
public record InventoryKardexResponse(
        boolean partial,
        List<String> coverage,
        Summary summary,
        List<Row> items,
        int page,
        int size,
        long totalItems,
        int totalPages) {

    public InventoryKardexResponse {
        coverage = List.copyOf(coverage);
        items = List.copyOf(items);
    }

    /** Somente quando um produto é filtrado; saldo e custo atuais consideram todo o histórico. */
    public record Summary(
            String currentBalance,
            String currentAverageCost,
            String filteredInboundQuantity,
            String filteredOutboundQuantity,
            int filteredInboundMovements,
            int filteredOutboundMovements) {
    }

    public record Row(
            UUID movementId,
            UUID productId,
            String sku,
            String description,
            String unit,
            LocalDate date,
            InventoryKardexOrigin origin,
            InventoryAdjustmentType adjustmentType,
            String reason,
            String note,
            String quantityIn,
            String quantityOut,
            String balanceAfter,
            String unitCostApplied,
            String averageCostAfter,
            Long version) {
    }
}
