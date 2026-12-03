package com.finemp.accounting.sync.schedule;

public class AccountingSyncScheduleConflictException extends RuntimeException {

    public enum Reason {
        STALE_VERSION
    }

    private final Reason reason;

    public AccountingSyncScheduleConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
