package com.finemp.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finemp.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** #804 — taxas mensais persistidas e ingestão idempotente, sem HTTP (provider fake). */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EconomicIndexRateIngestionIntegrationTest {

    @Autowired EconomicIndexRateIngestionService ingestion;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM economic_index_monthly_rates");
    }

    @Test
    void newMonthsAreStoredWithExactRatesAndRepeatedIngestionIsIdempotent() {
        var response = response(EconomicIndexType.IPCA, "2026-01", "2026-04",
                value(EconomicIndexType.IPCA, "2026-01", "0.44"),
                value(EconomicIndexType.IPCA, "2026-02", "-0.12"),
                value(EconomicIndexType.IPCA, "2026-04", "0"));

        var first = ingestion.ingest(response);
        assertThat(first.inserted()).isEqualTo(3);
        assertThat(first.conflicts()).isEmpty();

        var again = ingestion.ingest(response(EconomicIndexType.IPCA, "2026-01", "2026-04",
                value(EconomicIndexType.IPCA, "2026-01", "0.4400"),
                value(EconomicIndexType.IPCA, "2026-02", "-0.12"),
                value(EconomicIndexType.IPCA, "2026-04", "0.00")));
        assertThat(again.inserted()).isZero();
        assertThat(again.unchanged()).isEqualTo(3);

        var stored = ingestion.read(EconomicIndexType.IPCA, YearMonth.of(2026, 1), YearMonth.of(2026, 4));
        // Março não veio: continua ausente, não vira zero.
        assertThat(stored).extracting(EconomicIndexMonthlyRate::getMonth)
                .containsExactly(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 4));
        assertThat(stored).extracting(rate -> rate.getRatePercent().toPlainString())
                .containsExactly("0.440000", "-0.120000", "0.000000");
        assertThat(stored).allMatch(rate -> rate.getOrigin() == EconomicIndexRateOrigin.BCB_SGS);
    }

    @Test
    void divergentRevisionAndManualRowsArePreservedAndReported() {
        ingestion.ingest(response(EconomicIndexType.IGP_M, "2026-01", "2026-01",
                value(EconomicIndexType.IGP_M, "2026-01", "0.27")));
        jdbc.update("""
                INSERT INTO economic_index_monthly_rates
                    (id, index_type, reference_month, rate_percent, origin, updated_at, version)
                VALUES (gen_random_uuid(), 'IGP_M', DATE '2026-02-01', 0.5, 'MANUAL', now(), 0)
                """);

        var result = ingestion.ingest(response(EconomicIndexType.IGP_M, "2026-01", "2026-03",
                value(EconomicIndexType.IGP_M, "2026-01", "0.31"),
                value(EconomicIndexType.IGP_M, "2026-02", "0.50"),
                value(EconomicIndexType.IGP_M, "2026-03", "0.10")));

        assertThat(result.inserted()).isEqualTo(1);
        assertThat(result.unchanged()).isZero();
        assertThat(result.conflicts()).extracting(EconomicIndexRateIngestionService.Conflict::month)
                .containsExactly(YearMonth.of(2026, 1), YearMonth.of(2026, 2));
        assertThat(result.conflicts().get(1).storedOrigin()).isEqualTo(EconomicIndexRateOrigin.MANUAL);

        var stored = ingestion.read(EconomicIndexType.IGP_M, YearMonth.of(2026, 1), YearMonth.of(2026, 3));
        assertThat(stored).extracting(rate -> rate.getRatePercent().toPlainString())
                .containsExactly("0.270000", "0.500000", "0.100000");
        assertThat(stored.get(1).getOrigin()).isEqualTo(EconomicIndexRateOrigin.MANUAL);
    }

    @Test
    void oneFailingSeriesDoesNotUndoTheOthers() {
        EconomicIndexProvider provider = request -> {
            if (request.type() == EconomicIndexType.INCC) throw new IllegalStateException("stub failure");
            if (request.type() == EconomicIndexType.INPC) {
                // Valor fora do contrato (mais de 6 casas) invalida a série inteira.
                return new EconomicIndexProvider.Response(request, List.of(
                        new EconomicIndexMonthlyValue(request.type(), YearMonth.of(2026, 1), new BigDecimal("0.1")),
                        new EconomicIndexMonthlyValue(request.type(), YearMonth.of(2026, 2), new BigDecimal("0.1234567"))));
            }
            return new EconomicIndexProvider.Response(request, List.of(
                    new EconomicIndexMonthlyValue(request.type(), YearMonth.of(2026, 1), new BigDecimal("0.33"))));
        };

        var results = ingestion.refresh(provider, List.of(
                request(EconomicIndexType.IPCA),
                request(EconomicIndexType.INCC),
                request(EconomicIndexType.INPC),
                request(EconomicIndexType.IGP_DI)));

        assertThat(results).extracting(EconomicIndexRateIngestionService.SeriesResult::failed)
                .containsExactly(false, true, true, false);
        assertThat(jdbc.queryForList("SELECT index_type FROM economic_index_monthly_rates ORDER BY index_type", String.class))
                .containsExactly("IGP_DI", "IPCA");
    }

    @Test
    void seriesStayIndependentEvenInsideACallerTransaction() {
        EconomicIndexProvider provider = request -> new EconomicIndexProvider.Response(request, List.of(
                new EconomicIndexMonthlyValue(request.type(), YearMonth.of(2026, 1),
                        new BigDecimal(request.type() == EconomicIndexType.INPC ? "0.1234567" : "0.21"))));

        var outer = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        var results = outer.execute(status -> ingestion.refresh(provider, List.of(
                request(EconomicIndexType.IPCA),
                request(EconomicIndexType.INPC),
                request(EconomicIndexType.IGP_M))));

        assertThat(results).extracting(EconomicIndexRateIngestionService.SeriesResult::failed)
                .containsExactly(false, true, false);
        assertThat(jdbc.queryForList("SELECT index_type FROM economic_index_monthly_rates ORDER BY index_type", String.class))
                .containsExactly("IGP_M", "IPCA");
    }

    @Test
    void invalidIntervalsAndRatesFailClosed() {
        assertThatThrownBy(() -> ingestion.read(EconomicIndexType.IPCA, YearMonth.of(2026, 2), YearMonth.of(2026, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EconomicIndexMonthlyRate.normalize(new BigDecimal("1234567")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EconomicIndexMonthlyRate.normalize(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static EconomicIndexProvider.Request request(EconomicIndexType type) {
        return new EconomicIndexProvider.Request(type, YearMonth.of(2026, 1), YearMonth.of(2026, 2));
    }

    private static EconomicIndexProvider.Response response(
            EconomicIndexType type, String start, String end, EconomicIndexMonthlyValue... values) {
        return new EconomicIndexProvider.Response(
                new EconomicIndexProvider.Request(type, YearMonth.parse(start), YearMonth.parse(end)),
                List.of(values));
    }

    private static EconomicIndexMonthlyValue value(EconomicIndexType type, String month, String percent) {
        return new EconomicIndexMonthlyValue(type, YearMonth.parse(month), new BigDecimal(percent));
    }
}
