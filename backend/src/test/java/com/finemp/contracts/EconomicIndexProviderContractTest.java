package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class EconomicIndexProviderContractTest {

    @Test
    void exposesOnlyTheFiveConfirmedBusinessIndexTypes() {
        assertThat(EconomicIndexType.values())
                .containsExactly(
                        EconomicIndexType.IPCA,
                        EconomicIndexType.IGP_M,
                        EconomicIndexType.INPC,
                        EconomicIndexType.INCC,
                        EconomicIndexType.IGP_DI);
    }

    @Test
    void monthlyValueRequiresIdentityMonthAndExactDecimalButAcceptsZeroAndNegativeRates() {
        var zero = new EconomicIndexMonthlyValue(
                EconomicIndexType.IPCA,
                YearMonth.of(2026, 1),
                BigDecimal.ZERO);
        var negative = new EconomicIndexMonthlyValue(
                EconomicIndexType.IGP_M,
                YearMonth.of(2026, 2),
                new BigDecimal("-0.45"));

        assertThat(zero.percent()).isEqualByComparingTo("0");
        assertThat(negative.percent()).isEqualByComparingTo("-0.45");

        assertThatNullPointerException()
                .isThrownBy(() -> new EconomicIndexMonthlyValue(
                        null, YearMonth.of(2026, 1), BigDecimal.ONE));
        assertThatNullPointerException()
                .isThrownBy(() -> new EconomicIndexMonthlyValue(
                        EconomicIndexType.IPCA, null, BigDecimal.ONE));
        assertThatNullPointerException()
                .isThrownBy(() -> new EconomicIndexMonthlyValue(
                        EconomicIndexType.IPCA, YearMonth.of(2026, 1), null));
    }

    @Test
    void requestRequiresAValidInclusiveRange() {
        var request = new EconomicIndexProvider.Request(
                EconomicIndexType.INPC,
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 12));

        assertThat(request.startInclusive()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(request.endInclusive()).isEqualTo(YearMonth.of(2026, 12));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EconomicIndexProvider.Request(
                        EconomicIndexType.INPC,
                        YearMonth.of(2026, 12),
                        YearMonth.of(2026, 1)));
    }

    @Test
    void missingMonthsRemainMissingInsteadOfBeingSynthesizedAsZero() {
        EconomicIndexProvider provider = request -> List.of(
                new EconomicIndexMonthlyValue(
                        request.type(),
                        request.startInclusive(),
                        new BigDecimal("0.31")),
                new EconomicIndexMonthlyValue(
                        request.type(),
                        request.endInclusive(),
                        new BigDecimal("0.27")));

        var values = provider.read(new EconomicIndexProvider.Request(
                EconomicIndexType.IPCA,
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 3)));

        assertThat(values).extracting(EconomicIndexMonthlyValue::month)
                .containsExactly(
                        YearMonth.of(2026, 1),
                        YearMonth.of(2026, 3));
    }

    @Test
    void providerContractIsInfrastructureAgnostic() {
        assertThat(EconomicIndexProvider.class.getDeclaredMethods())
                .extracting(java.lang.reflect.Method::getName)
                .containsExactly("read");

        assertThat(EconomicIndexProvider.class.getName()).doesNotContain("Bcb", "Http", "Sgs");
        assertThat(EconomicIndexMonthlyValue.class.getName()).doesNotContain("Entity", "Jpa");
    }
}
