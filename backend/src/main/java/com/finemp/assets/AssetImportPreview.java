package com.finemp.assets;

import java.util.List;

public record AssetImportPreview(
        int ready,
        int alreadyExists,
        int invalid,
        List<Row> rows) {

    public record Row(
            int rowNumber,
            String assetTag,
            String description,
            AssetImportStatus status) {
    }
}
