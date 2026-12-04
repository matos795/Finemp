package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class BcbSgsEconomicIndexProviderTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void mapsAllConfirmedIndexTypesToTheirSgsCodes() {
        assertThat(BcbSgsEconomicIndexProvider.sgsCode(EconomicIndexType.IPCA)).isEqualTo(433);
        assertThat(BcbSgsEconomicIndexProvider.sgsCode(EconomicIndexType.IGP_M)).isEqualTo(189);
        assertThat(BcbSgsEconomicIndexProvider.sgsCode(EconomicIndexType.INPC)).isEqualTo(188);
        assertThat(BcbSgsEconomicIndexProvider.sgsCode(EconomicIndexType.INCC)).isEqualTo(192);
        assertThat(BcbSgsEconomicIndexProvider.sgsCode(EconomicIndexType.IGP_DI)).isEqualTo(190);
    }

    @Test
    void readsMonthlyValuesAsExactDecimalsAndKeepsMissingMonthsMissing() throws Exception {
        startServer(exchange -> respond(exchange, 200, """
                [
                  {"data":"01/01/2026","valor":"0.31"},
                  {"data":"01/03/2026","valor":"-0.45"},
                  {"data":"01/04/2026","valor":"0"}
                ]
                """));

        var provider = provider(Duration.ofSeconds(2));
        var request = new EconomicIndexProvider.Request(
                EconomicIndexType.IPCA,
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 4));

        var response = provider.read(request);

        assertThat(response.values())
                .extracting(value -> value.month().toString())
                .containsExactly("2026-01", "2026-03", "2026-04");
        assertThat(response.values())
                .extracting(value -> value.percent().toPlainString())
                .containsExactly("0.31", "-0.45", "0");
        assertThat(response.values())
                .extracting(EconomicIndexMonthlyValue::month)
                .doesNotContain(YearMonth.of(2026, 2));
    }

    @Test
    void buildsAnInclusiveDateRangeRequestForTheSelectedSeries() throws Exception {
        var requested = new java.util.concurrent.atomic.AtomicReference<String>();
        startServer(exchange -> {
            requested.set(exchange.getRequestURI().toString());
            respond(exchange, 200, "[]");
        });

        provider(Duration.ofSeconds(2)).read(new EconomicIndexProvider.Request(
                EconomicIndexType.IGP_M,
                YearMonth.of(2026, 2),
                YearMonth.of(2026, 4)));

        assertThat(requested.get())
                .startsWith("/dados/serie/bcdata.sgs.189/dados?")
                .contains("formato=json")
                .contains("dataInicial=01%2F02%2F2026")
                .contains("dataFinal=30%2F04%2F2026");
    }

    @Test
    void rejectsValuesOutsideTheRequestedIntervalInsteadOfSilentlyChangingTheContract() throws Exception {
        startServer(exchange -> respond(exchange, 200, """
                [{"data":"01/12/2025","valor":"0.20"}]
                """));

        var provider = provider(Duration.ofSeconds(2));

        assertThatThrownBy(() -> provider.read(new EconomicIndexProvider.Request(
                EconomicIndexType.IPCA,
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 2))))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("intervalo");
    }

    @Test
    void failsOnNonSuccessfulStatusAndInvalidJson() throws Exception {
        startServer(exchange -> respond(exchange, 503, "unavailable"));
        assertThatThrownBy(() -> provider(Duration.ofSeconds(2)).read(request()))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("HTTP 503");

        stopServer();
        startServer(exchange -> respond(exchange, 200, "{not-json"));
        assertThatThrownBy(() -> provider(Duration.ofSeconds(2)).read(request()))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("JSON");
    }

    @Test
    void httpClientTimeoutWinningTheRaceIsStillReportedAsTimeout() {
        // #796: o HttpClient usa o mesmo limite do future e pode vencer a corrida.
        var failure = new java.util.concurrent.ExecutionException(
                new java.net.http.HttpTimeoutException("request timed out"));
        assertThat(BcbSgsEconomicIndexProvider.executionFailure(failure))
                .hasMessageContaining("tempo");

        var connect = new java.util.concurrent.ExecutionException(
                new java.io.IOException(new java.net.http.HttpConnectTimeoutException("connect")));
        assertThat(BcbSgsEconomicIndexProvider.executionFailure(connect))
                .hasMessageContaining("tempo");

        var other = new java.util.concurrent.ExecutionException(new java.io.IOException("reset"));
        assertThat(BcbSgsEconomicIndexProvider.executionFailure(other))
                .hasMessage("Falha de comunicação com BCB/SGS.");
    }

    @Test
    void timesOutWithoutRetryingForever() throws Exception {
        var hits = new java.util.concurrent.atomic.AtomicInteger();
        startServer(exchange -> {
            hits.incrementAndGet();
            try {
                Thread.sleep(300);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            respond(exchange, 200, "[]");
        });

        assertThatThrownBy(() -> provider(Duration.ofMillis(50)).read(request()))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("tempo");

        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void timesOutWhenHeadersArriveButResponseBodyStalls() throws Exception {
        startServer(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("[".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            try {
                Thread.sleep(300);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.getResponseBody().write("]".getBytes(StandardCharsets.UTF_8));
        });

        assertThatThrownBy(() -> provider(Duration.ofMillis(50)).read(request()))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("tempo");
    }

    @Test
    void rejectsInvalidBaseUriAndOversizedResponses() throws Exception {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new BcbSgsEconomicIndexProvider(
                        URI.create("file:///tmp/sgs"),
                        Duration.ofSeconds(1),
                        1024));

        startServer(exchange -> respond(exchange, 200, "[" + " ".repeat(2048) + "]"));

        assertThatThrownBy(() -> new BcbSgsEconomicIndexProvider(
                baseUri(),
                Duration.ofSeconds(2),
                128).read(request()))
                .isInstanceOf(BcbSgsEconomicIndexProviderException.class)
                .hasMessageContaining("tamanho");
    }

    private EconomicIndexProvider.Request request() {
        return new EconomicIndexProvider.Request(
                EconomicIndexType.IPCA,
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 2));
    }

    private BcbSgsEconomicIndexProvider provider(Duration timeout) {
        return new BcbSgsEconomicIndexProvider(baseUri(), timeout, 1_048_576);
    }

    private URI baseUri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    private void startServer(ExchangeHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } finally {
                exchange.close();
            }
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
