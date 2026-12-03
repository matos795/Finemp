package com.finemp.inventory;

import java.math.BigDecimal;

record InventoryProductValues(
        String sku,
        String description,
        String unit,
        BigDecimal salePrice,
        BigDecimal minimumQuantity,
        String ncm,
        String ean) {
}
