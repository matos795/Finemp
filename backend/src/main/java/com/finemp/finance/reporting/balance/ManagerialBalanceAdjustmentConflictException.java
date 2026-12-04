package com.finemp.finance.reporting.balance;

public class ManagerialBalanceAdjustmentConflictException extends RuntimeException {

    public enum Reason {
        STALE_VERSION
    }

    private final Reason reason;

    public ManagerialBalanceAdjustmentConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
