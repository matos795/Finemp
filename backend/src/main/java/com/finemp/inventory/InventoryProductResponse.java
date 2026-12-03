package com.finemp.inventory;

import java.math.BigDecimal;
import java.util.UUID;

public record InventoryProductResponse(
        UUID id,
        String sku,
        String description,
        String unit,
        String salePrice,
        String minimumQuantity,
        String ncm,
        String ean,
        boolean active,
        long version) {

    static InventoryProductResponse from(InventoryProduct product) {
        return new InventoryProductResponse(
                product.getId(),
                product.getSku(),
                product.getDescription(),
                product.getUnit(),
                money(product.getSalePrice()),
                quantity(product.getMinimumQuantity()),
                product.getNcm(),
                product.getEan(),
                product.isActive(),
                product.getVersion());
    }

    private static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }

    private static String quantity(BigDecimal value) {
        return value.setScale(3).toPlainString();
    }
}
