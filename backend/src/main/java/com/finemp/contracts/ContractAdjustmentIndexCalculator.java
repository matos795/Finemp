package com.finemp.contracts;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Acumula percentuais mensais de índice econômico para reajustes contratuais (#706 / F14).
 *
 * <p>Este componente é puro: não consulta BCB, não persiste série e não altera contratos.</p>
 */
public final class ContractAdjustmentIndexCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final MathContext MC = MathContext.DECIMAL128;

    private ContractAdjustmentIndexCalculator() {
    }

    public static Result calculate(
            YearMonth startInclusive,
            YearMonth endInclusive,
            Map<YearMonth, BigDecimal> monthlyRates) {

        if (startInclusive == null
                || endInclusive == null
                || monthlyRates == null
                || endInclusive.isBefore(startInclusive)) {
            throw new IllegalArgumentException("Intervalo de índice contratual inválido.");
        }

        BigDecimal factor = BigDecimal.ONE;
        var missingMonths = new ArrayList<YearMonth>();

        for (YearMonth month = startInclusive;
                !month.isAfter(endInclusive);
                month = month.plusMonths(1)) {
            BigDecimal monthlyRate = monthlyRates.get(month);
            if (monthlyRate == null) {
                missingMonths.add(month);
                continue;
            }

            BigDecimal monthlyFactor = BigDecimal.ONE.add(monthlyRate.divide(HUNDRED, MC), MC);
            factor = factor.multiply(monthlyFactor, MC);
        }

        BigDecimal partialAccumulatedPercent = factor
                .subtract(BigDecimal.ONE, MC)
                .multiply(HUNDRED, MC);

        List<YearMonth> missing = List.copyOf(missingMonths);
        boolean complete = missing.isEmpty();

        return new Result(
                complete ? partialAccumulatedPercent : null,
                partialAccumulatedPercent,
                missing,
                complete);
    }

    public record Result(
            BigDecimal accumulatedPercent,
            BigDecimal partialAccumulatedPercent,
            List<YearMonth> missingMonths,
            boolean complete) {
    }
}
