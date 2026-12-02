package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** #383: competências de cobrança de um contrato (regra homologada, sem enum de periodicidade). */
class ContractBillingScheduleTest {

    private static ContractBillingSchedule schedule(
            LocalDate start, LocalDate end, int period, int day, boolean nextMonth) {
        return new ContractBillingSchedule(start, end, period, day, nextMonth);
    }

    @Test
    void acceptsOnlyTheHomologatedPeriods() {
        for (int period : new int[] {1, 2, 3, 6, 12}) {
            assertThatCode(() -> schedule(LocalDate.of(2026, 1, 1), null, period, 10, false))
                    .doesNotThrowAnyException();
        }
        for (int period : new int[] {0, 4, 5, 7, 24, -1}) {
            assertThatThrownBy(() -> schedule(LocalDate.of(2026, 1, 1), null, period, 10, false))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 6, 12})
    void cycleIsAnchoredOnTheStartCompetence(int period) {
        // Início no meio do mês: a âncora é a competência, não o dia.
        var rule = schedule(LocalDate.of(2025, 11, 20), null, period, 10, false);

        var competences = rule.competencesThrough(YearMonth.of(2027, 1));

        assertThat(competences.getFirst()).isEqualTo(YearMonth.of(2025, 11));
        for (int i = 1; i < competences.size(); i++) {
            assertThat(competences.get(i)).isEqualTo(competences.get(i - 1).plusMonths(period));
        }
        assertThat(competences.getLast()).isBeforeOrEqualTo(YearMonth.of(2027, 1));
        assertThat(competences).hasSize(14 / period + 1);
        assertThat(rule.includes(YearMonth.of(2025, 10))).isFalse();
    }

    @Test
    void quarterlyAndYearlyContractsSkipTheMonthsOutsideTheCycle() {
        var quarterly = schedule(LocalDate.of(2026, 2, 1), null, 3, 5, false);
        assertThat(quarterly.includes(YearMonth.of(2026, 2))).isTrue();
        assertThat(quarterly.includes(YearMonth.of(2026, 3))).isFalse();
        assertThat(quarterly.includes(YearMonth.of(2026, 5))).isTrue();
        assertThat(quarterly.includes(YearMonth.of(2027, 2))).isTrue();

        var yearly = schedule(LocalDate.of(2026, 2, 1), null, 12, 5, false);
        assertThat(yearly.competencesThrough(YearMonth.of(2028, 12)))
                .containsExactly(YearMonth.of(2026, 2), YearMonth.of(2027, 2), YearMonth.of(2028, 2));
    }

    @Test
    void dueDayIsClampedToTheLastDayIncludingLeapFebruary() {
        var day31 = schedule(LocalDate.of(2026, 1, 1), null, 1, 31, false);
        assertThat(day31.dueDate(YearMonth.of(2026, 2))).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(day31.dueDate(YearMonth.of(2028, 2))).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(day31.dueDate(YearMonth.of(2026, 4))).isEqualTo(LocalDate.of(2026, 4, 30));
        assertThat(day31.dueDate(YearMonth.of(2026, 5))).isEqualTo(LocalDate.of(2026, 5, 31));

        var day29 = schedule(LocalDate.of(2026, 1, 1), null, 1, 29, false);
        assertThat(day29.dueDate(YearMonth.of(2027, 2))).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(day29.dueDate(YearMonth.of(2028, 2))).isEqualTo(LocalDate.of(2028, 2, 29));

        var day30 = schedule(LocalDate.of(2026, 1, 1), null, 1, 30, false);
        assertThat(day30.dueDate(YearMonth.of(2026, 2))).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void dueInTheFollowingMonthCrossesTheYear() {
        var next = schedule(LocalDate.of(2026, 1, 1), null, 1, 31, true);
        assertThat(next.dueDate(YearMonth.of(2026, 1))).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(next.dueDate(YearMonth.of(2026, 12))).isEqualTo(LocalDate.of(2027, 1, 31));
    }

    @Test
    void endOfValidityIsInclusiveByCompetence() {
        // Término no dia 1 ainda inclui a competência inteira.
        var rule = schedule(LocalDate.of(2026, 1, 15), LocalDate.of(2026, 4, 1), 1, 10, false);

        assertThat(rule.competencesThrough(YearMonth.of(2026, 12)))
                .containsExactly(
                        YearMonth.of(2026, 1),
                        YearMonth.of(2026, 2),
                        YearMonth.of(2026, 3),
                        YearMonth.of(2026, 4));
        assertThat(rule.includes(YearMonth.of(2026, 5))).isFalse();

        var bimonthly = schedule(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 30), 2, 10, false);
        assertThat(bimonthly.competencesThrough(YearMonth.of(2026, 12)))
                .containsExactly(YearMonth.of(2026, 1), YearMonth.of(2026, 3));
    }

    @Test
    void targetBeforeTheStartHasNoCompetence() {
        var rule = schedule(LocalDate.of(2026, 6, 1), null, 1, 10, false);
        assertThat(rule.competencesThrough(YearMonth.of(2026, 5))).isEmpty();
        assertThat(rule.competencesThrough(YearMonth.of(2026, 6))).containsExactly(YearMonth.of(2026, 6));
    }
}
