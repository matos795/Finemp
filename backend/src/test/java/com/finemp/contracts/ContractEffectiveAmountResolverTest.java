package com.finemp.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finemp.contracts.ContractEffectiveAmountResolver.AppliedAdjustment;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractEffectiveAmountResolverTest {

    private static AppliedAdjustment adj(String date, String from, String to, String appliedAt) {
        return new AppliedAdjustment(
                LocalDate.parse(date), new BigDecimal(from), new BigDecimal(to), Instant.parse(appliedAt));
    }

    @Test
    void withoutHistoryUsesContractAmount() {
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1000.00"), List.of(), YearMonth.of(2026, 5)))
                .isEqualByComparingTo("1000.00");
    }

    @Test
    void beforeFirstAdjustmentUsesFirstFromValue() {
        var history = List.of(adj("2026-03-10", "1000.00", "1050.00", "2026-03-01T12:00:00Z"));
        // Contrato já está no valor reajustado; competência anterior ao reajuste usa o "de".
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1050.00"), history, YearMonth.of(2026, 2)))
                .isEqualByComparingTo("1000.00");
    }

    @Test
    void adjustmentCountsFromItsMonthEvenWhenDatedLaterInTheMonth() {
        var history = List.of(adj("2026-03-25", "1000.00", "1050.00", "2026-03-01T12:00:00Z"));
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1050.00"), history, YearMonth.of(2026, 3)))
                .isEqualByComparingTo("1050.00");
    }

    @Test
    void usesLastAdjustmentUpToCompetenceRegardlessOfInputOrder() {
        var history = List.of(
                adj("2027-03-01", "1050.00", "1102.50", "2027-02-20T12:00:00Z"),
                adj("2026-03-01", "1000.00", "1050.00", "2026-02-20T12:00:00Z"));
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1102.50"), history, YearMonth.of(2026, 12)))
                .isEqualByComparingTo("1050.00");
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1102.50"), history, YearMonth.of(2027, 3)))
                .isEqualByComparingTo("1102.50");
    }

    @Test
    void sameDateTieIsBrokenByApplicationInstant() {
        var history = List.of(
                adj("2026-03-01", "1050.00", "1100.00", "2026-03-02T12:00:00Z"),
                adj("2026-03-01", "1000.00", "1050.00", "2026-03-01T12:00:00Z"));
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1100.00"), history, YearMonth.of(2026, 3)))
                .isEqualByComparingTo("1100.00");
        assertThat(ContractEffectiveAmountResolver.amountFor(
                new BigDecimal("1100.00"), history, YearMonth.of(2026, 2)))
                .isEqualByComparingTo("1000.00");
    }

    @Test
    void appliesPercentageWithHalfUpCents() {
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("4.625"), false))
                .isEqualTo(new BigDecimal("1046.25"));
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("333.33"), new BigDecimal("0.0015"), false))
                .isEqualTo(new BigDecimal("333.33")); // exato: 333.334999995
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("100.00"), new BigDecimal("0.005"), false))
                .isEqualTo(new BigDecimal("100.01")); // exato: 100.005 → meio para cima
    }

    @Test
    void negativePercentageNeedsExplicitConfirmationOtherwiseIsZero() {
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("-2.5"), false))
                .isEqualTo(new BigDecimal("1000.00"));
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("-2.5"), true))
                .isEqualTo(new BigDecimal("975.00"));
    }

    @Test
    void rejectsPercentageBeyondOneHundredInAbsoluteValue() {
        assertThatThrownBy(() -> ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("100.01"), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("-100.01"), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ContractEffectiveAmountResolver.adjustedAmount(
                new BigDecimal("1000.00"), new BigDecimal("100"), false))
                .isEqualTo(new BigDecimal("2000.00"));
    }

    @Test
    void rejectsMissingInputs() {
        assertThatThrownBy(() -> ContractEffectiveAmountResolver.amountFor(null, List.of(), YearMonth.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContractEffectiveAmountResolver.amountFor(BigDecimal.ONE, null, YearMonth.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContractEffectiveAmountResolver.adjustedAmount(BigDecimal.ONE, null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nextAdjustmentDateIsTwelveMonthsLater() {
        assertThat(ContractEffectiveAmountResolver.nextAdjustmentDate(LocalDate.parse("2026-02-28")))
                .isEqualTo(LocalDate.parse("2027-02-28"));
    }
}
