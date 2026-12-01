package com.finemp.accounting.classification.importing;

import java.util.UUID;

public record GestaoClassificationPreviewRow(
        int sourceRow,
        String accountKey,
        UUID accountId,
        String accountDescription,
        String currentDreClassification,
        String currentDreOpenClassification,
        String currentEbitdaClassification,
        String targetDreClassification,
        String targetDreOpenClassification,
        String targetEbitdaClassification,
        GestaoClassificationImportStatus status,
        boolean newCatalogEntry) {
}
