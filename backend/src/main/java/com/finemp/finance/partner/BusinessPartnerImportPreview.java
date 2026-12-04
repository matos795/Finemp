package com.finemp.finance.partner;

import java.util.List;

public record BusinessPartnerImportPreview(
        int ready,
        int alreadyExists,
        int invalid,
        List<Row> rows) {

    public record Row(
            int rowNumber,
            String name,
            BusinessPartnerImportStatus status) {
    }
}
