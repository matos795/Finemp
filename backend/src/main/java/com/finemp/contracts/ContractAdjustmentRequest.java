package com.finemp.contracts;

/**
 * Aplica um reajuste (#810). {@code percent} em texto decimal exato (até 4 casas);
 * {@code indexType} nulo = reajuste sem índice (digitado).
 */
public record ContractAdjustmentRequest(
        String percent,
        Boolean negativeConfirmed,
        EconomicIndexType indexType,
        Long expectedVersion) {
}
