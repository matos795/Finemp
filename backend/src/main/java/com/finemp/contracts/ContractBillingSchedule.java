package com.finemp.contracts;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Competências de cobrança de um contrato (#383).
 *
 * <p>Regra homologada: periodicidade numérica em meses (1, 2, 3, 6 ou 12), ciclo ancorado na
 * competência de início, vigência inclusiva por competência, vencimento no mês da competência ou
 * no seguinte, com o dia limitado ao último dia do mês.
 */
public record ContractBillingSchedule(
        LocalDate startDate,
        LocalDate endDate,
        int periodMonths,
        int billingDay,
        boolean dueNextMonth) {

    private static final Set<Integer> PERIODS = Set.of(1, 2, 3, 6, 12);

    public ContractBillingSchedule {
        if (startDate == null
                || endDate != null && endDate.isBefore(startDate)
                || !isSupportedPeriod(periodMonths)
                || billingDay < 1
                || billingDay > 31) {
            throw new IllegalArgumentException("Periodicidade de cobrança inválida.");
        }
    }

    public static boolean isSupportedPeriod(int months) {
        return PERIODS.contains(months);
    }

    public YearMonth anchor() {
        return YearMonth.from(startDate);
    }

    public boolean includes(YearMonth competence) {
        if (competence.isBefore(anchor())) return false;
        if (endDate != null && competence.isAfter(YearMonth.from(endDate))) return false;
        return ChronoUnit.MONTHS.between(anchor(), competence) % periodMonths == 0;
    }

    /** Todas as competências do ciclo, da âncora até o alvo (inclusive). */
    public List<YearMonth> competencesThrough(YearMonth target) {
        YearMonth last = endDate == null || target.isBefore(YearMonth.from(endDate))
                ? target
                : YearMonth.from(endDate);
        var result = new ArrayList<YearMonth>();
        for (YearMonth current = anchor(); !current.isAfter(last); current = current.plusMonths(periodMonths)) {
            result.add(current);
        }
        return result;
    }

    public LocalDate dueDate(YearMonth competence) {
        return ContractBillingDate.in(dueNextMonth ? competence.plusMonths(1) : competence, billingDay);
    }
}
