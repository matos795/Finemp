package com.finemp.inventory;

public class InventoryProductConflictException extends RuntimeException {
    public enum Reason {
        STALE_VERSION,
        DUPLICATE_SKU
    }

    private final Reason reason;

    public InventoryProductConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
