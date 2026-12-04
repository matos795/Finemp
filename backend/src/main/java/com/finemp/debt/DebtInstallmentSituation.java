package com.finemp.debt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * Situação da parcela derivada dos lançamentos vinculados (#772), como em
 * {@code situacaoDiv} da referência: paga só quando todos os vinculados estão baixados;
 * vencida quando algum em aberto venceu antes de hoje. Nada é gravado na parcela.
 */
record DebtInstallmentSituation(
        DebtInstallmentStatus status,
        LocalDate paymentDate,
        BigDecimal paidAmount) {

    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");

    static final DebtInstallmentSituation SCHEDULED =
            new DebtInstallmentSituation(DebtInstallmentStatus.SCHEDULED, null, ZERO_MONEY);

    /** Fato mínimo de um lançamento vinculado; o valor efetivo já considera o valor pago. */
    record EntryFact(LocalDate dueDate, LocalDate paymentDate, BigDecimal effectiveAmount) {
        EntryFact {
            if (dueDate == null || effectiveAmount == null || effectiveAmount.signum() < 0) {
                throw new IllegalArgumentException("Lançamento vinculado inválido.");
            }
        }
    }

    static DebtInstallmentSituation derive(List<EntryFact> entries, LocalDate today) {
        if (today == null) throw new IllegalArgumentException("Data de referência inválida.");
        if (entries == null || entries.isEmpty()) return SCHEDULED;

        boolean allPaid = true;
        boolean overdue = false;
        LocalDate lastPayment = null;
        BigDecimal paid = BigDecimal.ZERO;

        for (var entry : entries) {
            if (entry.paymentDate() == null) {
                allPaid = false;
                if (entry.dueDate().isBefore(today)) overdue = true;
            } else {
                paid = paid.add(entry.effectiveAmount());
                if (lastPayment == null || entry.paymentDate().isAfter(lastPayment)) {
                    lastPayment = entry.paymentDate();
                }
            }
        }

        BigDecimal paidAmount = paid.setScale(2, RoundingMode.UNNECESSARY);
        if (allPaid) {
            return new DebtInstallmentSituation(DebtInstallmentStatus.PAID, lastPayment, paidAmount);
        }
        return new DebtInstallmentSituation(
                overdue ? DebtInstallmentStatus.OVERDUE : DebtInstallmentStatus.OPEN,
                null,
                paidAmount);
    }
}
