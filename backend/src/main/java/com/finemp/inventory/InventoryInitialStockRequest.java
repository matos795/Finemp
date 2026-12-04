package com.finemp.inventory;

import java.time.LocalDate;

/**
 * Saldo inicial opcional na criação do produto (#744).
 *
 * <p>Não é atributo persistido do produto: quando presente, vira o primeiro
 * {@link InventoryAdjustment} (INBOUND) criado pelo serviço oficial de ajustes
 * na mesma transação do cadastro.</p>
 */
public record InventoryInitialStockRequest(
        String quantity,
        String unitCost,
        LocalDate date) {

    /** Motivo semântico de sistema do movimento de saldo inicial. */
    public static final String ADJUSTMENT_REASON = "Saldo inicial";
}
