package com.finemp.accounting.classification.importing;

import java.util.List;
import java.util.UUID;

public record GestaoClassificationPreviewResponse(
        String profile,
        UUID accountingSourceId,
        String fileSha256,
        String previewFingerprint,
        int totalRows,
        int uniqueMappings,
        int duplicateRowsIgnored,
        int readyCount,
        int alreadyMatchedCount,
        int wouldReclassifyCount,
        int accountNotFoundCount,
        int invalidCount,
        int conflictingDuplicateCount,
        int ambiguousAccountCount,
        int newCatalogEntryCount,
        int blockingIssueCount,
        List<GestaoClassificationPreviewRow> rows) {

    public static final String PROFILE = "GESTAO_PLANOQ_V1";

    public GestaoClassificationPreviewResponse {
        rows = List.copyOf(rows);
    }

    public boolean confirmable() {
        return blockingIssueCount == 0;
    }
}
