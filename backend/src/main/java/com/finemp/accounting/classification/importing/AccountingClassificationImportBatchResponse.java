package com.finemp.accounting.classification.importing;

import java.time.Instant;
import java.util.UUID;

public record AccountingClassificationImportBatchResponse(
        UUID id,
        UUID accountingSourceId,
        String fileSha256,
        AccountingClassificationImportBatchStatus status,
        Instant appliedAt,
        Instant revertedAt,
        int classifiedCount,
        int reclassifiedCount) {

    static AccountingClassificationImportBatchResponse from(AccountingClassificationImportBatch batch) {
        return new AccountingClassificationImportBatchResponse(
                batch.getId(),
                batch.getAccountingSourceId(),
                batch.getFileSha256(),
                batch.getStatus(),
                batch.getAppliedAt(),
                batch.getRevertedAt(),
                batch.getClassifiedCount(),
                batch.getReclassifiedCount());
    }
}
