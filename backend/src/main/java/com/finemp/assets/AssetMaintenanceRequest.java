package com.finemp.assets;

import java.time.LocalDate;

public record AssetMaintenanceRequest(
        Long expectedVersion,
        Long expectedAssetVersion,
        LocalDate maintenanceDate,
        String description,
        String amount,
        Integer odometerKm,
        Boolean markAssetInMaintenance) {
}
