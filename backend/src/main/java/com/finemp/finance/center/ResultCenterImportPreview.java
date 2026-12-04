package com.finemp.finance.center;

import java.util.List;

public record ResultCenterImportPreview(
        int ready,
        int alreadyExists,
        int invalid,
        List<Row> rows) {

    public record Row(
            int rowNumber,
            String code,
            String name,
            ResultCenterImportStatus status) {
    }
}
