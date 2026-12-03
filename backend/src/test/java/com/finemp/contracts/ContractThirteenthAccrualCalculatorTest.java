package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** #749 / F16: avos mensais inclusivos do 13º contratual. */
class ContractThirteenthAccrualCalculatorTest {

    @Test
    void fullYearHasTwelveAccrualMonths() {
        assertThat(count("2026-01-01", null, 2026)).isEqualTo(12);
    }

    @Test
    void startMonthCountsInFull() {
        assertThat(count("2026-03-31", null, 2026)).isEqualTo(10);
    }

    @Test
    void endMonthCountsInFull() {
        assertThat(count("2025-01-01", "2026-08-01", 2026)).isEqualTo(8);
    }

    @Test
    void intervalInsideTheYearIsInclusiveAtBothEnds() {
        assertThat(count("2026-03-31", "2026-08-01", 2026)).isEqualTo(6);
    }

    @Test
    void contractStartingInDecemberHasOneAccrualMonth() {
        assertThat(count("2026-12-31", null, 2026)).isEqualTo(1);
    }

    @Test
    void contractStartingAfterTheYearHasNoAccrual() {
        assertThat(count("2027-01-01", null, 2026)).isZero();
    }

    @Test
    void contractEndingBeforeTheYearHasNoAccrual() {
        assertThat(count("2024-01-01", "2025-12-31", 2026)).isZero();
    }

    @Test
    void contractSpanningTheWholeYearHasTwelveAccrualMonths() {
        assertThat(count("2024-11-30", "2028-02-01", 2026)).isEqualTo(12);
    }

    @Test
    void invalidDatesAndYearsFailClosed() {
        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 1, 31),
                2026))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Período do 13º contratual inválido.");

        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                null, null, 2026))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.of(2026, 1, 1), null, 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.of(2026, 1, 1), null, 10_000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.of(0, 1, 1), null, 2026))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.of(2026, 1, 1), LocalDate.of(10_000, 1, 1), 2026))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static int count(String start, String end, int year) {
        return ContractThirteenthAccrualCalculator.countMonths(
                LocalDate.parse(start),
                end == null ? null : LocalDate.parse(end),
                year);
    }
}
