package com.finemp.inventory;

public class InventoryAdjustmentConflictException extends RuntimeException {

    public enum Reason {
        STALE_VERSION,
        NEGATIVE_HISTORY,
        COST_HISTORY_INVALID,
        INACTIVE_PRODUCT
    }

    private final Reason reason;

    public InventoryAdjustmentConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
