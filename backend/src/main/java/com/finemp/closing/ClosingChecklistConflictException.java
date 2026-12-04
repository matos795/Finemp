package com.finemp.closing;

public class ClosingChecklistConflictException extends RuntimeException {

    public enum Reason {
        STALE_VERSION
    }

    private final Reason reason;

    public ClosingChecklistConflictException(Reason reason) {
        super("Conflito de checklist: " + reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
