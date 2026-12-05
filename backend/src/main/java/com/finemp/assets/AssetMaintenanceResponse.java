package com.finemp.assets;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AssetMaintenanceResponse(
        UUID id,
        LocalDate maintenanceDate,
        String description,
        String amount,
        Integer odometerKm,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static AssetMaintenanceResponse from(AssetMaintenance maintenance) {
        return new AssetMaintenanceResponse(
                maintenance.getId(),
                maintenance.getMaintenanceDate(),
                maintenance.getDescription(),
                money(maintenance.getAmount()),
                maintenance.getOdometerKm(),
                maintenance.getVersion(),
                maintenance.getCreatedAt(),
                maintenance.getUpdatedAt());
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2).toPlainString();
    }
}
