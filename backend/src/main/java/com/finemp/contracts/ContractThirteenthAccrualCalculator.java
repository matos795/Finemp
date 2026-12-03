package com.finemp.contracts;

import java.time.LocalDate;

/**
 * F16: quantidade de avos mensais do 13º honorário contratual.
 *
 * <p>A regra é mensal e inclusiva: o mês de início e o mês de fim contam
 * integralmente. Não existe regra de 15 dias.</p>
 */
public final class ContractThirteenthAccrualCalculator {

    private ContractThirteenthAccrualCalculator() {
    }

    public static int countMonths(LocalDate startDate, LocalDate endDate, int year) {
        if (startDate == null
                || !supported(startDate)
                || endDate != null && !supported(endDate)
                || year < 1
                || year > 9999
                || endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Período do 13º contratual inválido.");
        }

        int startMonth = startDate.getYear() < year
                ? 1
                : startDate.getYear() == year
                        ? startDate.getMonthValue()
                        : 13;

        int endMonth;
        if (endDate == null || endDate.getYear() > year) {
            endMonth = 12;
        } else if (endDate.getYear() == year) {
            endMonth = endDate.getMonthValue();
        } else {
            endMonth = 0;
        }

        return Math.max(0, endMonth - startMonth + 1);
    }

    private static boolean supported(LocalDate date) {
        return date.getYear() >= 1 && date.getYear() <= 9999;
    }
}
