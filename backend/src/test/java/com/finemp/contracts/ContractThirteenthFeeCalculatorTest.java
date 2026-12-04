package com.finemp.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

/**
 * #748 / F16: parcela do 13º honorário contratual em novembro/dezembro
 * (referência homologada {@code valor13}). Dinheiro sempre BigDecimal.
 */
class ContractThirteenthFeeCalculatorTest {

    @Test
    void fullYearActiveInDecemberSplitsHalfInNovemberAndResidueInDecember() {
        // 1.200,00/mês, 12/12 avos → total 1.200,00: 600,00 + 600,00.
        assertThat(fee("2026-01-01", null, "1200.00", 1, "2026-11")).isEqualTo("600.00");
        assertThat(fee("2026-01-01", null, "1200.00", 1, "2026-12")).isEqualTo("600.00");
    }

    @Test
    void startInMarchAccruesTenTwelfths() {
        // 1.200,00 × 10/12 = 1.000,00 → 500,00 + 500,00.
        assertThat(fee("2026-03-15", null, "1200.00", 1, "2026-11")).isEqualTo("500.00");
        assertThat(fee("2026-03-15", null, "1200.00", 1, "2026-12")).isEqualTo("500.00");
    }

    @Test
    void contractEndedInAugustHasNothingInNovemberOrDecember() {
        assertThat(fee("2025-01-01", "2026-08-31", "1200.00", 1, "2026-11")).isEqualTo("0.00");
        assertThat(fee("2025-01-01", "2026-08-31", "1200.00", 1, "2026-12")).isEqualTo("0.00");
    }

    @Test
    void contractEndingInNovemberReceivesTheWholeProportionalTotalInNovember() {
        // 11/12 de 1.200,00 = 1.100,00, tudo em novembro; dezembro zero.
        assertThat(fee("2025-06-01", "2026-11-20", "1200.00", 1, "2026-11")).isEqualTo("1100.00");
        assertThat(fee("2025-06-01", "2026-11-20", "1200.00", 1, "2026-12")).isEqualTo("0.00");
    }

    @Test
    void contractStartingInNovemberIsActiveInBothMonths() {
        // 2/12 de 1.200,00 = 200,00 → 100,00 + 100,00.
        assertThat(fee("2026-11-10", null, "1200.00", 1, "2026-11")).isEqualTo("100.00");
        assertThat(fee("2026-11-10", null, "1200.00", 1, "2026-12")).isEqualTo("100.00");
    }

    @Test
    void oddCentsCloseInDecemberAsTheResidueOfTheTotal() {
        // 100,01 × 12/12 = 100,01 → novembro 50,01 (HALF_UP de 50,005), dezembro 50,00.
        assertThat(fee("2026-01-01", null, "100.01", 1, "2026-11")).isEqualTo("50.01");
        assertThat(fee("2026-01-01", null, "100.01", 1, "2026-12")).isEqualTo("50.00");
        // 1.000,00 × 7/12 = 583,333… → 291,67 + 291,66 (sem perder centavo).
        assertThat(fee("2026-06-01", null, "1000.00", 1, "2026-11")).isEqualTo("291.67");
        assertThat(fee("2026-06-01", null, "1000.00", 1, "2026-12")).isEqualTo("291.66");
    }

    @Test
    void periodicityDividesTheEffectiveAmount() {
        // Trimestral de 3.600,00 → mensal 1.200,00 → total 1.200,00.
        assertThat(fee("2026-01-01", null, "3600.00", 3, "2026-11")).isEqualTo("600.00");
        assertThat(fee("2026-01-01", null, "3600.00", 3, "2026-12")).isEqualTo("600.00");
    }

    @Test
    void expenseDisabledOrOtherMonthsHaveNoFee() {
        assertThat(ContractThirteenthFeeCalculator.feeFor(input(
                "2026-01-01", null, ContractDirection.EXPENSE, true, 1, "1200.00", "2026-11")))
                .isEqualByComparingTo("0");
        assertThat(ContractThirteenthFeeCalculator.feeFor(input(
                "2026-01-01", null, ContractDirection.INCOME, false, 1, "1200.00", "2026-11")))
                .isEqualByComparingTo("0");
        for (String month : new String[] {"2026-01", "2026-06", "2026-10"}) {
            assertThat(fee("2026-01-01", null, "1200.00", 1, month)).isEqualTo("0.00");
        }
    }

    @Test
    void contractOutsideTheYearHasNoFee() {
        assertThat(fee("2027-01-01", null, "1200.00", 1, "2026-12")).isEqualTo("0.00");
        assertThat(fee("2024-01-01", "2025-12-31", "1200.00", 1, "2026-11")).isEqualTo("0.00");
    }

    @Test
    void contractStartingInDecemberIsAnOpenBusinessPointAndFailsClosed() {
        // PONTO ABERTO de #748: a semântica diz "dezembro recebe o total", o código legado
        // trata como ativo em novembro. Nenhum dos dois é escolhido silenciosamente.
        for (String month : new String[] {"2026-11", "2026-12"}) {
            assertThatThrownBy(() -> fee("2026-12-05", null, "1200.00", 1, month))
                    .isInstanceOf(ContractThirteenthFeePolicyPendingException.class);
        }
        // Em outros anos o início em dezembro não interfere.
        assertThat(fee("2025-12-05", null, "1200.00", 1, "2026-11")).isEqualTo("600.00");
    }

    @Test
    void invalidInputsFailClosed() {
        assertInvalid(() -> fee("2026-05-01", "2026-04-30", "1200.00", 1, "2026-11"));
        assertInvalid(() -> fee("2026-01-01", null, "-1.00", 1, "2026-11"));
        assertInvalid(() -> fee("2026-01-01", null, "1.001", 1, "2026-11"));
        assertInvalid(() -> fee("2026-01-01", null, "1200.00", 0, "2026-11"));
        assertInvalid(() -> fee("2026-01-01", null, "1200.00", 5, "2026-11"));
        assertInvalid(() -> ContractThirteenthFeeCalculator.feeFor(null));
        assertInvalid(() -> ContractThirteenthFeeCalculator.feeFor(new ContractThirteenthFeeCalculator.Input(
                null, null, ContractDirection.INCOME, true, 1, new BigDecimal("1.00"), YearMonth.of(2026, 11))));
        assertInvalid(() -> ContractThirteenthFeeCalculator.feeFor(new ContractThirteenthFeeCalculator.Input(
                LocalDate.of(2026, 1, 1), null, null, true, 1, new BigDecimal("1.00"), YearMonth.of(2026, 11))));
        assertInvalid(() -> ContractThirteenthFeeCalculator.feeFor(new ContractThirteenthFeeCalculator.Input(
                LocalDate.of(2026, 1, 1), null, ContractDirection.INCOME, true, 1, null, YearMonth.of(2026, 11))));
        assertInvalid(() -> ContractThirteenthFeeCalculator.feeFor(new ContractThirteenthFeeCalculator.Input(
                LocalDate.of(2026, 1, 1), null, ContractDirection.INCOME, true, 1, new BigDecimal("1.00"), null)));
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Parâmetros do 13º contratual inválidos.");
    }

    private static String fee(String start, String end, String amount, int period, String competence) {
        return ContractThirteenthFeeCalculator.feeFor(input(
                start, end, ContractDirection.INCOME, true, period, amount, competence))
                .toPlainString();
    }

    private static ContractThirteenthFeeCalculator.Input input(
            String start,
            String end,
            ContractDirection direction,
            boolean enabled,
            int period,
            String amount,
            String competence) {
        return new ContractThirteenthFeeCalculator.Input(
                LocalDate.parse(start),
                end == null ? null : LocalDate.parse(end),
                direction,
                enabled,
                period,
                new BigDecimal(amount),
                YearMonth.parse(competence));
    }
}
