package com.finemp.finance.reporting;

import static com.finemp.finance.category.CashActivity.*;
import static com.finemp.finance.category.FinancialDirection.*;
import static com.finemp.finance.category.OperationalDreLine.*;
import static org.assertj.core.api.Assertions.*;

import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** #761 — núcleo puro e compartilhado de prazos do ciclo financeiro. */
class FinancialCycleCalculatorTest {

    @Test
    void reproducesWeightedGrantedAndRealTermsWithExplicitWindow() {
        var result = FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 3, 2),
                LocalDate.of(2026, 3, 31),
                List.of(
                        item(INCOME, "3000.00", "2026-03-10", "2026-04-09", null, null, OPERATING, REC),
                        item(INCOME, "1500.00", "2026-03-05", "2026-03-15", "2026-03-25", "1500.00", OPERATING, REC),
                        item(EXPENSE, "1200.00", "2026-03-11", "2026-04-10", null, null, OPERATING, CUS),
                        item(EXPENSE, "300.00", "2026-03-04", "2026-03-14", "2026-03-14", "310.00", OPERATING, DADM),
                        item(EXPENSE, "999.00", "2026-03-08", "2026-04-08", null, null, INVESTING, DADM),
                        item(EXPENSE, "800.00", "2026-03-15", "2026-04-05", null, null, OPERATING, DPES)));

        assertThat(result.days()).isEqualTo(30);
        assertThat(result.sales().emittedTitles()).isEqualTo(2);
        assertThat(result.sales().settledTitles()).isEqualTo(1);
        assertThat(result.sales().daily()).isEqualByComparingTo("150");
        assertThat(result.sales().grantedDays()).isEqualByComparingTo("23.33333333333333333333333333333333");
        assertThat(result.sales().realDays()).isEqualByComparingTo("20");
        assertThat(result.purchases().emittedTitles()).isEqualTo(2);
        assertThat(result.purchases().settledTitles()).isEqualTo(1);
        assertThat(result.purchases().daily()).isEqualByComparingTo("50");
        assertThat(result.purchases().grantedDays()).isEqualByComparingTo("26");
        assertThat(result.purchases().realDays()).isEqualByComparingTo("10");
    }

    @Test
    void preservesReferenceFiltersAndFallsBackToGrantedWhenNothingWasPaid() {
        var result = FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31),
                List.of(
                        item(INCOME, "310.00", "2026-03-01", "2026-03-31", null, null, FINANCING, REC),
                        item(EXPENSE, "310.00", "2026-03-01", "2026-03-31", null, null, OPERATING, OUT),
                        item(EXPENSE, "999.00", "2026-03-01", "2026-03-31", null, null, OPERATING, DPES)));

        assertThat(result.sales().preferredDays()).isEqualByComparingTo("30");
        assertThat(result.purchases().preferredDays()).isEqualByComparingTo("30");
        assertThat(result.sales().realDays()).isNull();
        assertThat(result.purchases().realDays()).isNull();
    }

    @Test
    void realTermUsesEffectivePaidAmountAndIncludesOlderDocumentsPaidInsideTheWindow() {
        var result = FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31),
                List.of(
                        item(INCOME, "1000.00", "2026-01-01", "2026-01-31", "2026-03-01", "100.00", OPERATING, REC),
                        item(INCOME, "1000.00", "2026-02-01", "2026-03-03", "2026-03-03", "900.00", OPERATING, REC)));

        assertThat(result.sales().emittedTitles()).isEqualTo(0);
        assertThat(result.sales().settledTitles()).isEqualTo(2);
        assertThat(result.sales().grantedDays()).isNull();
        assertThat(result.sales().realDays()).isEqualByComparingTo("32.9");
        assertThat(result.sales().preferredDays()).isEqualByComparingTo("32.9");
    }

    @Test
    void exposesPunctualityDelayAdjustmentsBandsOpenBalanceAndPartners() {
        var clientA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        var clientB = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

        var result = FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31),
                List.of(
                        itemWithPartner(INCOME, "100.00", "2026-03-01", "2026-03-31", "2026-03-31", "110.00", OPERATING, REC, clientA, "Cliente A"),
                        itemWithPartner(INCOME, "200.00", "2026-03-01", "2026-03-11", "2026-03-21", "180.00", OPERATING, REC, clientA, "Cliente A"),
                        itemWithPartner(INCOME, "300.00", "2026-03-01", "2026-03-30", "2026-03-25", "300.00", OPERATING, REC, clientB, "Cliente B"),
                        itemWithPartner(INCOME, "50.00", "2026-03-10", "2026-03-10", null, null, OPERATING, REC, clientB, "Cliente B"),
                        itemWithPartner(INCOME, "400.00", "2026-02-01", "2026-03-05", null, null, OPERATING, REC, clientA, "Cliente A")));

        var sales = result.sales();

        assertThat(sales.onTimePercent()).isEqualByComparingTo("0.6949152542372881355932203389830508");
        assertThat(sales.averageDelayDays()).isEqualByComparingTo("3.050847457627118644067796610169492");
        assertThat(sales.interestAmount()).isEqualByComparingTo("10.00");
        assertThat(sales.discountAmount()).isEqualByComparingTo("20.00");
        assertThat(sales.sightAmount()).isEqualByComparingTo("50.00");
        assertThat(sales.anticipated().titles()).isEqualTo(1);
        assertThat(sales.anticipated().amount()).isEqualByComparingTo("300.00");
        assertThat(sales.anticipated().averageDays()).isEqualByComparingTo("5");

        assertThat(sales.openAmount()).isEqualByComparingTo("450.00");
        assertThat(sales.overdueAmount()).isEqualByComparingTo("450.00");
        assertThat(sales.openDelayDays()).isEqualByComparingTo("23.11111111111111111111111111111111");
        assertThat(sales.balanceTermDays()).isEqualByComparingTo("21.46153846153846153846153846153846");

        assertThat(sales.bands())
                .extracting(FinancialCycleCalculator.Band::label, FinancialCycleCalculator.Band::titles)
                .containsExactly(
                        tuple("À vista", 1L),
                        tuple("1 a 30", 3L),
                        tuple("31 a 60", 0L),
                        tuple("61 a 90", 0L),
                        tuple("Acima de 90", 0L));
        assertThat(sales.bands().get(0).amount()).isEqualByComparingTo("50.00");
        assertThat(sales.bands().get(1).amount()).isEqualByComparingTo("600.00");

        assertThat(sales.partners()).hasSize(2);
        assertThat(sales.partners().get(0).partnerId()).isEqualTo(clientA);
        assertThat(sales.partners().get(0).partnerName()).isEqualTo("Cliente A");
        assertThat(sales.partners().get(0).volume()).isEqualByComparingTo("300.00");
        assertThat(sales.partners().get(0).overdueOpen()).isEqualByComparingTo("400.00");
        assertThat(sales.partners().get(1).partnerId()).isEqualTo(clientB);
    }

    @Test
    void zeroWeightProducesNullTermsAndInvalidWindowIsRejected() {
        var result = FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31),
                List.of());

        assertThat(result.sales().daily()).isEqualByComparingTo("0");
        assertThat(result.sales().grantedDays()).isNull();
        assertThat(result.sales().realDays()).isNull();
        assertThat(result.sales().preferredDays()).isNull();

        assertThatThrownBy(() -> FinancialCycleCalculator.calculate(
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 3, 31),
                List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static FinancialCycleCalculator.Item itemWithPartner(
            FinancialDirection direction,
            String nominal,
            String document,
            String due,
            String paid,
            String actual,
            CashActivity activity,
            OperationalDreLine dre,
            UUID partnerId,
            String partnerName) {
        return new FinancialCycleCalculator.Item(
                direction,
                new BigDecimal(nominal),
                LocalDate.parse(document),
                LocalDate.parse(due),
                paid == null ? null : LocalDate.parse(paid),
                actual == null ? null : new BigDecimal(actual),
                activity,
                dre,
                partnerId,
                partnerName);
    }

    private static FinancialCycleCalculator.Item item(
            FinancialDirection direction,
            String nominal,
            String document,
            String due,
            String paid,
            String actual,
            CashActivity activity,
            OperationalDreLine dre) {
        var doc = LocalDate.parse(document);
        return new FinancialCycleCalculator.Item(
                direction,
                new BigDecimal(nominal),
                doc,
                LocalDate.parse(due),
                paid == null ? null : LocalDate.parse(paid),
                actual == null ? null : new BigDecimal(actual),
                activity,
                dre);
    }
}
