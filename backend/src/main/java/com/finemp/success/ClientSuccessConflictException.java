package com.finemp.success;

public class ClientSuccessConflictException extends RuntimeException {

    public enum Reason {
        STALE_VERSION,
        DECISION_HAS_ACTIONS
    }

    private final Reason reason;

    public ClientSuccessConflictException(Reason reason) {
        super("Conflito de sucesso do cliente: " + reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
