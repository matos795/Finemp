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
    void zeroDenominatorIsUnavailableInsteadOfInventedZero() {
        assertThat(FinancialIndicatorsReadService.ratio(
                BigDecimal.ONE,
                BigDecimal.ZERO)).isNull();
        assertThat(FinancialIndicatorsReadService.percent(
                BigDecimal.ONE,
                BigDecimal.ZERO)).isNull();
    }

    @Test
    void lossPreservesNegativeSign() {
        assertThat(FinancialIndicatorsReadService.percent(
                new BigDecimal("-10.00"),
                new BigDecimal("100.00")))
                .isEqualByComparingTo("-10.0");
    }
}
