package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** #706 / F14: composição mensal do índice de reajuste contratual. */
class ContractAdjustmentIndexCalculatorTest {

    @Test
    void compoundsMonthlyPercentagesInsteadOfAddingThem() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-02"),
                Map.of(
                        ym("2026-01"), dec("10"),
                        ym("2026-02"), dec("10")));

        assertThat(result.complete()).isTrue();
        assertThat(result.missingMonths()).isEmpty();
        assertThat(result.accumulatedPercent()).isEqualByComparingTo("21");
        assertThat(result.partialAccumulatedPercent()).isEqualByComparingTo("21");
    }

    @Test
    void keepsDecimalCompositionExact() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-02"),
                Map.of(
                        ym("2026-01"), dec("1"),
                        ym("2026-02"), dec("2")));

        assertThat(result.accumulatedPercent()).isEqualByComparingTo("3.02");
    }

    @Test
    void negativeMonthlyRateParticipatesInTheProduct() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-02"),
                Map.of(
                        ym("2026-01"), dec("10"),
                        ym("2026-02"), dec("-5")));

        assertThat(result.accumulatedPercent()).isEqualByComparingTo("4.5");
    }

    @Test
    void zeroRateIsANeutralFactor() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-03"),
                Map.of(
                        ym("2026-01"), dec("2.5"),
                        ym("2026-02"), BigDecimal.ZERO,
                        ym("2026-03"), dec("1")));

        assertThat(result.accumulatedPercent()).isEqualByComparingTo("3.525");
    }

    @Test
    void missingMonthMakesTheFullAccumulationUnavailableButKeepsPartialEvidence() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-03"),
                Map.of(
                        ym("2026-01"), dec("1"),
                        ym("2026-03"), dec("2")));

        assertThat(result.complete()).isFalse();
        assertThat(result.accumulatedPercent()).isNull();
        assertThat(result.partialAccumulatedPercent()).isEqualByComparingTo("3.02");
        assertThat(result.missingMonths()).containsExactly(ym("2026-02"));
    }

    @Test
    void nullRateIsTreatedAsMissingEvidenceForThatMonth() {
        var rates = new java.util.HashMap<YearMonth, BigDecimal>();
        rates.put(ym("2026-01"), dec("1"));
        rates.put(ym("2026-02"), null);

        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"),
                ym("2026-02"),
                rates);

        assertThat(result.complete()).isFalse();
        assertThat(result.accumulatedPercent()).isNull();
        assertThat(result.partialAccumulatedPercent()).isEqualByComparingTo("1");
        assertThat(result.missingMonths()).containsExactly(ym("2026-02"));
    }

    @Test
    void oneMonthIntervalReturnsThatMonthsRate() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-07"),
                ym("2026-07"),
                Map.of(ym("2026-07"), dec("-0.35")));

        assertThat(result.complete()).isTrue();
        assertThat(result.accumulatedPercent()).isEqualByComparingTo("-0.35");
    }

    @Test
    void ratesOutsideTheRequestedIntervalDoNotAffectTheResult() {
        var result = ContractAdjustmentIndexCalculator.calculate(
                ym("2026-02"),
                ym("2026-03"),
                Map.of(
                        ym("2026-01"), dec("999"),
                        ym("2026-02"), dec("1"),
                        ym("2026-03"), dec("2"),
                        ym("2026-04"), dec("-999")));

        assertThat(result.accumulatedPercent()).isEqualByComparingTo("3.02");
    }

    @Test
    void invalidArgumentsFailClosed() {
        assertThatThrownBy(() -> ContractAdjustmentIndexCalculator.calculate(
                ym("2026-03"), ym("2026-02"), Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Intervalo de índice contratual inválido.");

        assertThatThrownBy(() -> ContractAdjustmentIndexCalculator.calculate(
                null, ym("2026-02"), Map.of()))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ContractAdjustmentIndexCalculator.calculate(
                ym("2026-01"), ym("2026-02"), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static YearMonth ym(String value) {
        return YearMonth.parse(value);
    }

    private static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }
}
