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
        var zero = value(EconomicIndexType.IPCA, "2026-01", "0");
        var negative = value(EconomicIndexType.IGP_M, "2026-02", "-0.45");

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
        var request = request(EconomicIndexType.INPC, "2026-01", "2026-12");

        assertThat(request.startInclusive()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(request.endInclusive()).isEqualTo(YearMonth.of(2026, 12));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> request(EconomicIndexType.INPC, "2026-12", "2026-01"));
    }

    @Test
    void missingMonthsRemainMissingInsteadOfBeingSynthesizedAsZero() {
        EconomicIndexProvider provider = request -> new EconomicIndexProvider.Response(
                request,
                List.of(
                        new EconomicIndexMonthlyValue(
                                request.type(),
                                request.startInclusive(),
                                new BigDecimal("0.31")),
                        new EconomicIndexMonthlyValue(
                                request.type(),
                                request.endInclusive(),
                                new BigDecimal("0.27"))));

        var response = provider.read(request(
                EconomicIndexType.IPCA,
                "2026-01",
                "2026-03"));

        assertThat(response.values())
                .extracting(EconomicIndexMonthlyValue::month)
                .containsExactly(
                        YearMonth.of(2026, 1),
                        YearMonth.of(2026, 3));
    }

    @Test
    void responseRejectsAnotherIndexOutsideMonthsAndDuplicateMonths() {
        var request = request(EconomicIndexType.IPCA, "2026-01", "2026-03");

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EconomicIndexProvider.Response(
                        request,
                        List.of(value(EconomicIndexType.IGP_M, "2026-01", "0.20"))));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EconomicIndexProvider.Response(
                        request,
                        List.of(value(EconomicIndexType.IPCA, "2025-12", "0.20"))));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new EconomicIndexProvider.Response(
                        request,
                        List.of(
                                value(EconomicIndexType.IPCA, "2026-02", "0.20"),
                                value(EconomicIndexType.IPCA, "2026-02", "0.21"))));
    }

    @Test
    void responseIsImmutableAtTheProviderBoundary() {
        var mutable = new java.util.ArrayList<EconomicIndexMonthlyValue>();
        mutable.add(value(EconomicIndexType.IPCA, "2026-01", "0.10"));

        var response = new EconomicIndexProvider.Response(
                request(EconomicIndexType.IPCA, "2026-01", "2026-02"),
                mutable);
        mutable.clear();

        assertThat(response.values()).hasSize(1);
        assertThatThrownBy(() -> response.values().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void providerContractIsInfrastructureAgnostic() {
        assertThat(EconomicIndexProvider.class.getDeclaredMethods())
                .extracting(java.lang.reflect.Method::getName)
                .containsExactly("read");

        assertThat(EconomicIndexProvider.class.getName()).doesNotContain("Bcb", "Http", "Sgs");
        assertThat(EconomicIndexMonthlyValue.class.getName()).doesNotContain("Entity", "Jpa");
    }

    private static EconomicIndexProvider.Request request(
            EconomicIndexType type,
            String start,
            String end) {
        return new EconomicIndexProvider.Request(type, YearMonth.parse(start), YearMonth.parse(end));
    }

    private static EconomicIndexMonthlyValue value(
            EconomicIndexType type,
            String month,
            String percent) {
        return new EconomicIndexMonthlyValue(type, YearMonth.parse(month), new BigDecimal(percent));
    }
}
