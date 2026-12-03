package com.finemp.inventory;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;

public record InventoryAdjustmentRequest(
        @NotNull UUID productId,
        @NotNull InventoryAdjustmentType type,
        @NotNull LocalDate adjustmentDate,
        String quantity,
        String countedQuantity,
        String unitCost,
        @NotBlank @Size(min = 2, max = 120) String reason,
        @Size(max = 500) String note,
        Long expectedVersion) {
}
