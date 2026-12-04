package com.finemp.inventory;

import java.time.LocalDate;

public record InventoryProductImportRow(
        String sku,
        String description,
        String unit,
        String salePrice,
        String minimumQuantity,
        String ncm,
        String ean,
        String initialStockQuantity,
        String initialStockUnitCost,
        LocalDate initialStockDate) {

    InventoryProductRequest toRequest() {
        InventoryInitialStockRequest initialStock = hasAnyInitialStockField()
                ? new InventoryInitialStockRequest(
                        initialStockQuantity,
                        initialStockUnitCost,
                        initialStockDate)
                : null;

        return new InventoryProductRequest(
                sku,
                description,
                unit,
                salePrice,
                minimumQuantity,
                ncm,
                ean,
                null,
                initialStock);
    }

    boolean hasAnyInitialStockField() {
        return hasText(initialStockQuantity)
                || hasText(initialStockUnitCost)
                || initialStockDate != null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
