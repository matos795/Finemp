package com.finemp.debt;

/**
 * Situação derivada da parcela (#772), nunca gravada:
 * SCHEDULED sem lançamento vinculado; PAID com todos os vinculados baixados;
 * OVERDUE com algum em aberto vencido; OPEN nos demais casos.
 */
public enum DebtInstallmentStatus {
    SCHEDULED,
    OPEN,
    OVERDUE,
    PAID
}
