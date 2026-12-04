package com.finemp.contracts;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

/**
 * Valor vigente de contrato por competência e cálculo de um reajuste (#810).
 *
 * <p>Puro: não persiste histórico nem altera cobranças. Espelha a referência
 * ({@code valorVigente} / {@code aplicarReajuste}): o valor da competência é o último
 * "para" cujo mês do reajuste é ≤ competência; antes do primeiro reajuste vale o "de" do
 * primeiro; sem histórico vale o valor do contrato. Empate de data: ordem de aplicação.</p>
 */
public final class ContractEffectiveAmountResolver {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Comparator<AppliedAdjustment> CHRONOLOGICAL = Comparator
            .comparing(AppliedAdjustment::date)
            .thenComparing(AppliedAdjustment::appliedAt);

    private ContractEffectiveAmountResolver() {
    }

    public record AppliedAdjustment(LocalDate date, BigDecimal from, BigDecimal to, Instant appliedAt) {
        public AppliedAdjustment {
            if (date == null || from == null || to == null || appliedAt == null
                    || from.signum() < 0 || to.signum() < 0) {
                throw invalid();
            }
        }
    }

    public static BigDecimal amountFor(
            BigDecimal contractAmount,
            List<AppliedAdjustment> history,
            YearMonth competence) {

        if (contractAmount == null || history == null || competence == null) throw invalid();
        var ordered = history.stream().sorted(CHRONOLOGICAL).toList();
        BigDecimal amount = ordered.isEmpty() ? contractAmount : ordered.get(0).from();
        for (var adjustment : ordered) {
            if (!YearMonth.from(adjustment.date()).isAfter(competence)) amount = adjustment.to();
        }
        return cents(amount);
    }

    /**
     * {@code para = valor × (1 + pct/100)} em centavos, meio para cima. Percentual negativo
     * sem confirmação explícita vira 0 (referência); |pct| > 100 é recusado.
     */
    public static BigDecimal adjustedAmount(BigDecimal amount, BigDecimal percent, boolean negativeConfirmed) {
        if (amount == null || percent == null || amount.signum() < 0) throw invalid();
        if (percent.abs().compareTo(HUNDRED) > 0) throw invalid();
        BigDecimal effective = percent.signum() < 0 && !negativeConfirmed ? BigDecimal.ZERO : percent;
        BigDecimal factor = BigDecimal.ONE.add(effective.movePointLeft(2));
        return cents(amount.multiply(factor));
    }

    public static LocalDate nextAdjustmentDate(LocalDate adjustmentDate) {
        if (adjustmentDate == null) throw invalid();
        return adjustmentDate.plusMonths(12);
    }

    private static BigDecimal cents(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Reajuste contratual inválido.");
    }
}
