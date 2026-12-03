package com.finemp.accounting.classification.importing;

public enum GestaoClassificationImportStatus {
    READY,
    ALREADY_MATCHED,
    WOULD_RECLASSIFY,
    ACCOUNT_NOT_FOUND,
    INVALID_CLASSIFICATION,
    INACTIVE_CLASSIFICATION,
    CONFLICTING_DUPLICATE,
    AMBIGUOUS_ACCOUNT_KEY
}
