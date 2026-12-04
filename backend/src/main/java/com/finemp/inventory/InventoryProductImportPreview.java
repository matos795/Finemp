package com.finemp.inventory;

import java.util.List;

public record InventoryProductImportPreview(
        int ready,
        int alreadyExists,
        int invalid,
        List<Row> rows) {

    public record Row(
            int rowNumber,
            String sku,
            String description,
            InventoryProductImportStatus status) {
    }
}
