package com.finemp.inventory;

public record InventoryProductImportApplyResult(
        int created,
        int alreadyExists) {
}
