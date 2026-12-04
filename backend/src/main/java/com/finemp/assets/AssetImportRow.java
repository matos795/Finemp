package com.finemp.assets;

import java.time.LocalDate;

public record AssetImportRow(
        String assetTag,
        String description,
        AssetCategory category,
        String brandModel,
        String serialNumber,
        LocalDate acquisitionDate,
        String acquisitionValue,
        Integer quantity,
        String location,
        String responsible,
        Integer usefulLifeMonths,
        String residualPercent,
        Boolean depreciable,
        LocalDate depreciationStartDate,
        LocalDate warrantyUntil,
        String notes) {

    AssetRequest toRequest() {
        return new AssetRequest(
                assetTag,
                description,
                category,
                brandModel,
                serialNumber,
                acquisitionDate,
                acquisitionValue,
                quantity,
                null,
                null,
                null,
                location,
                responsible,
                usefulLifeMonths,
                residualPercent,
                depreciable,
                depreciationStartDate,
                null,
                warrantyUntil,
                notes,
                null);
    }
}
