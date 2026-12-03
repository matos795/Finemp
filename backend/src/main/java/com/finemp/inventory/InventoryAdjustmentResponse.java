package com.finemp.inventory;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InventoryAdjustmentResponse(
        UUID id,
        UUID productId,
        LocalDate adjustmentDate,
        String type,
        String quantityDelta,
        String unitCost,
        String reason,
        String note,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static InventoryAdjustmentResponse from(InventoryAdjustment adjustment) {
        return new InventoryAdjustmentResponse(
                adjustment.getId(),
                adjustment.getProduct().getId(),
                adjustment.getAdjustmentDate(),
                adjustment.getType().name(),
                adjustment.getQuantityDelta().toPlainString(),
                adjustment.getUnitCost() == null ? null : adjustment.getUnitCost().toPlainString(),
                adjustment.getReason(),
                adjustment.getNote(),
                adjustment.getVersion(),
                adjustment.getCreatedAt(),
                adjustment.getUpdatedAt());
    }
}
