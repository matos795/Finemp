package com.finemp.finance.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FinancialIndicatorsReadServiceTest {

    @Test
    void currentLiquidityUsesCurrentAssetsOverCurrentLiabilities() {
        assertThat(FinancialIndicatorsReadService.ratio(
                new BigDecimal("185425.97"),
                new BigDecimal("114445.56")))
                .isEqualByComparingTo("1.6202");
    }

    @Test
    void immediateLiquidityUsesCashOverCurrentLiabilities() {
        assertThat(FinancialIndicatorsReadService.ratio(
                new BigDecimal("22904.69"),
                new BigDecimal("114445.56")))
                .isEqualByComparingTo("0.2001");
    }

    @Test
    void generalAndQuickLiquidityUseBalanceTotals() {
        assertThat(FinancialIndicatorsReadService.ratio(
                new BigDecimal("250.00"),
                new BigDecimal("125.00")))
                .isEqualByComparingTo("2.0000");

        assertThat(FinancialIndicatorsReadService.ratio(
                new BigDecimal("180.00"),
                new BigDecimal("120.00")))
                .isEqualByComparingTo("1.5000");
    }

    @Test
    void debtIndicatorsUseLiabilitiesAndEquity() {
        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("90.00"),
                new BigDecimal("300.00")))
                .isEqualByComparingTo("30.0");

        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("40.00"),
                new BigDecimal("200.00")))
                .isEqualByComparingTo("20.0");
    }

    @Test
    void balanceIndicatorsCoverWorkingCapitalCompositionAndImmobilization() {
        assertThat(new BigDecimal("180.00").subtract(new BigDecimal("120.00")))
                .isEqualByComparingTo("60.00");

        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("120.00"),
                new BigDecimal("200.00")))
                .isEqualByComparingTo("60.0");

        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("80.00"),
                new BigDecimal("160.00")))
                .isEqualByComparingTo("50.0");
    }

    @Test
    void returnRatiosAreExplicitPercentages() {
        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("16016.61"),
                new BigDecimal("75280.61")))
                .isEqualByComparingTo("21.3");

        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("16016.61"),
                new BigDecimal("185425.97")))
                .isEqualByComparingTo("8.6");
    }

    @Test
    void nearZeroDenominatorIsUnavailableInsteadOfInventingAnExtremeRatio() {
        for (String denominator : new String[]{"0", "0.004", "-0.004"}) {
            assertThat(FinancialIndicatorsReadService.ratio(
                    BigDecimal.ONE,
                    new BigDecimal(denominator))).isNull();
            assertThat(FinancialIndicatorsReadService.percent(
                    BigDecimal.ONE,
                    new BigDecimal(denominator))).isNull();
        }

        assertThat(FinancialIndicatorsReadService.ratio(
                BigDecimal.ONE,
                new BigDecimal("0.005"))).isEqualByComparingTo("200.0000");
    }

    @Test
    void lossPreservesNegativeSign() {
        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("-10.00"),
                new BigDecimal("100.00")))
                .isEqualByComparingTo("-10.0");
    }
}
