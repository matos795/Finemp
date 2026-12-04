package com.finemp.accounting.classification;

public class DreClassificationConflictException extends RuntimeException {
    public enum Reason { STALE_VERSION, INACTIVE_CLASSIFICATION }

    private final Reason reason;

    public DreClassificationConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
