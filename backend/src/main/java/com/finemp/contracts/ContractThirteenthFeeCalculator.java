package com.finemp.contracts;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * F16 (#748): parcela do 13º honorário contratual na competência, portada de
 * {@code valor13} da referência homologada. Cálculo puro: não persiste, não gera
 * cobrança nem lançamento.
 *
 * <ul>
 *   <li>só contrato de entrada (INCOME) com 13º habilitado, e só em novembro/dezembro;</li>
 *   <li>total = valor vigente ÷ periodicidade × avos ÷ 12 (avos inclusivos, #750);</li>
 *   <li>novembro: metade do total (HALF_UP, 2 casas) se ativo em dezembro; o total se
 *       encerra em novembro; zero se encerrou antes;</li>
 *   <li>dezembro: total menos a metade de novembro (resíduo, sem perder centavo); zero se
 *       encerrou antes de dezembro.</li>
 * </ul>
 *
 * <p>O valor vigente da competência vem resolvido de outra camada (histórico de reajuste
 * fica fora daqui). O total é mantido como razão exata até o arredondamento da parcela:
 * estabilização decimal deliberada do {@code r2} em ponto flutuante do legado.</p>
 */
public final class ContractThirteenthFeeCalculator {

    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");

    private ContractThirteenthFeeCalculator() {
    }

    public static BigDecimal feeFor(Input input) {
        if (input == null) throw invalid();

        int month = input.competence().getMonthValue();
        if (input.direction() != ContractDirection.INCOME
                || !input.enabled()
                || month != 11 && month != 12) {
            return ZERO_MONEY;
        }

        int year = input.competence().getYear();
        int accrualMonths = ContractThirteenthAccrualCalculator.countMonths(
                input.startDate(),
                input.endDate(),
                year);
        if (accrualMonths == 0) {
            return ZERO_MONEY;
        }

        if (input.startDate().getYear() == year && input.startDate().getMonthValue() == 12) {
            throw new ContractThirteenthFeePolicyPendingException();
        }

        YearMonth endMonth = input.endDate() == null ? null : YearMonth.from(input.endDate());
        boolean activeInNovember = endMonth == null || !endMonth.isBefore(YearMonth.of(year, 11));
        boolean activeInDecember = endMonth == null || !endMonth.isBefore(YearMonth.of(year, 12));

        // total = amount × avos ÷ (periodicidade × 12), mantido como numerador/denominador.
        BigDecimal numerator = input.effectiveContractAmount()
                .multiply(BigDecimal.valueOf(accrualMonths));
        BigDecimal denominator = BigDecimal.valueOf(input.billingPeriodMonths() * 12L);
        BigDecimal half = numerator.divide(
                denominator.multiply(BigDecimal.TWO),
                2,
                RoundingMode.HALF_UP);

        if (month == 11) {
            if (!activeInNovember) return ZERO_MONEY;
            return activeInDecember
                    ? half
                    : numerator.divide(denominator, 2, RoundingMode.HALF_UP);
        }

        if (!activeInDecember) return ZERO_MONEY;
        BigDecimal novemberShare = activeInNovember ? half : BigDecimal.ZERO;
        return numerator
                .subtract(novemberShare.multiply(denominator))
                .divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Parâmetros do 13º contratual inválidos.");
    }

    /**
     * Fatos mínimos do contrato na competência, sem depender da entidade.
     *
     * @param effectiveContractAmount valor vigente na competência, já resolvido (≥ 0, até 2 casas)
     */
    public record Input(
            LocalDate startDate,
            LocalDate endDate,
            ContractDirection direction,
            boolean enabled,
            int billingPeriodMonths,
            BigDecimal effectiveContractAmount,
            YearMonth competence) {

        public Input {
            if (startDate == null
                    || endDate != null && endDate.isBefore(startDate)
                    || direction == null
                    || competence == null
                    || !ContractBillingSchedule.isSupportedPeriod(billingPeriodMonths)
                    || effectiveContractAmount == null
                    || effectiveContractAmount.signum() < 0) {
                throw invalid();
            }
            try {
                effectiveContractAmount = effectiveContractAmount.setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException exception) {
                throw invalid();
            }
        }
    }
}
