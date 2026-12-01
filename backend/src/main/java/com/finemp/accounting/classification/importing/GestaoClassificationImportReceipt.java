package com.finemp.accounting.classification.importing;

import java.util.UUID;

public record GestaoClassificationImportReceipt(
        UUID batchId,
        UUID accountingSourceId,
        String fileSha256,
        int classifiedCount,
        int reclassifiedCount,
        int skippedAlreadyMatchedCount,
        int skippedAccountNotFoundCount,
        int createdCatalogEntryCount) {
}
