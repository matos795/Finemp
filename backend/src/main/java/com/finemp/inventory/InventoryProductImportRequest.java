package com.finemp.inventory;

import java.util.List;

public record InventoryProductImportRequest(
        List<InventoryProductImportRow> rows) {
}
