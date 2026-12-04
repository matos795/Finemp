package com.finemp.inventory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InventoryProductRequest(
        @Size(max = 40) String sku,
        @NotBlank @Size(min = 2, max = 150) String description,
        @NotBlank @Size(max = 10) String unit,
        @NotBlank String salePrice,
        @NotBlank String minimumQuantity,
        @Size(max = 10) String ncm,
        @Size(max = 14) String ean,
        Long expectedVersion,
        InventoryInitialStockRequest initialStock) {
}
