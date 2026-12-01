package com.finemp.accounting.classification.importing;

public final class GestaoClassificationImportException extends RuntimeException {
    public enum Reason {
        INVALID_FILE,
        INVALID_LAYOUT,
        RESOURCE_LIMIT,
        SOURCE_NOT_AVAILABLE,
        PREVIEW_FILE_MISMATCH,
        PREVIEW_CHANGED,
        BLOCKING_ISSUES,
        RECLASSIFICATION_CONFIRMATION_REQUIRED,
        IMPORT_BATCH_NOT_FOUND,
        IMPORT_ALREADY_REVERTED,
        IMPORT_REVERT_CONFLICT
    }

    private final Reason reason;

    public GestaoClassificationImportException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
