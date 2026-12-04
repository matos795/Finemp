package com.finemp.contracts;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class BcbSgsEconomicIndexProvider implements EconomicIndexProvider {

    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(12);
    static final int DEFAULT_MAX_RESPONSE_BYTES = 1_048_576;

    private static final DateTimeFormatter BCB_DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu");

    private final URI baseUri;
    private final Duration timeout;
    private final int maxResponseBytes;
    private final HttpClient httpClient;
    private final JsonMapper objectMapper;

    public BcbSgsEconomicIndexProvider(URI baseUri) {
        this(baseUri, DEFAULT_TIMEOUT, DEFAULT_MAX_RESPONSE_BYTES);
    }

    BcbSgsEconomicIndexProvider(
            URI baseUri,
            Duration timeout,
            int maxResponseBytes) {
        this.baseUri = validateBaseUri(baseUri);
        this.timeout = validateTimeout(timeout);
        if (maxResponseBytes <= 0) {
            throw new IllegalArgumentException("Limite de resposta BCB/SGS inválido.");
        }
        this.maxResponseBytes = maxResponseBytes;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.objectMapper = JsonMapper.builder().build();
    }

    @Override
    public Response read(Request request) {
        Objects.requireNonNull(request, "request");

        URI uri = requestUri(request);
        var httpRequest = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();

        CompletableFuture<HttpResponse<byte[]>> future = httpClient.sendAsync(
                httpRequest,
                responseInfo -> {
                    if (responseInfo.statusCode() < 200 || responseInfo.statusCode() >= 300) {
                        return HttpResponse.BodySubscribers.replacing(new byte[0]);
                    }
                    return new LimitedByteArraySubscriber(maxResponseBytes);
                });

        final HttpResponse<byte[]> response;
        try {
            response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException timeoutFailure) {
            future.cancel(true);
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS excedeu o tempo limite da consulta.",
                    timeoutFailure);
        } catch (InterruptedException interrupted) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BcbSgsEconomicIndexProviderException(
                    "Consulta BCB/SGS interrompida.",
                    interrupted);
        } catch (ExecutionException executionFailure) {
            throw executionFailure(executionFailure);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS respondeu HTTP " + response.statusCode() + ".");
        }

        return parse(request, response.body());
    }

    private Response parse(Request request, byte[] body) {
        final JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JacksonException invalidJson) {
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS retornou JSON inválido.",
                    invalidJson);
        }

        if (root == null || !root.isArray()) {
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS retornou JSON em formato inesperado.");
        }

        var values = new ArrayList<EconomicIndexMonthlyValue>();
        for (var item : root) {
            JsonNode dateNode = item.get("data");
            JsonNode valueNode = item.get("valor");
            if (dateNode == null || !dateNode.isTextual()
                    || valueNode == null || !valueNode.isValueNode()) {
                throw new BcbSgsEconomicIndexProviderException(
                        "BCB/SGS retornou item de série inválido.");
            }

            final YearMonth month;
            final BigDecimal percent;
            try {
                month = YearMonth.from(LocalDate.parse(dateNode.asText(), BCB_DATE));
                percent = new BigDecimal(valueNode.asText());
            } catch (DateTimeParseException | NumberFormatException invalidValue) {
                throw new BcbSgsEconomicIndexProviderException(
                        "BCB/SGS retornou data ou taxa inválida.",
                        invalidValue);
            }

            if (!request.contains(month)) {
                throw new BcbSgsEconomicIndexProviderException(
                        "BCB/SGS retornou valor fora do intervalo solicitado.");
            }

            values.add(new EconomicIndexMonthlyValue(
                    request.type(),
                    month,
                    percent));
        }

        values.sort(Comparator.comparing(EconomicIndexMonthlyValue::month));
        try {
            return new Response(request, values);
        } catch (IllegalArgumentException invalidResponse) {
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS retornou série mensal inconsistente.",
                    invalidResponse);
        }
    }

    private URI requestUri(Request request) {
        String start = BCB_DATE.format(request.startInclusive().atDay(1));
        String end = BCB_DATE.format(request.endInclusive().atEndOfMonth());

        String relative = "dados/serie/bcdata.sgs."
                + sgsCode(request.type())
                + "/dados?formato=json"
                + "&dataInicial=" + encode(start)
                + "&dataFinal=" + encode(end);

        return baseUri.resolve(relative);
    }

    static int sgsCode(EconomicIndexType type) {
        Objects.requireNonNull(type, "type");
        return switch (type) {
            case IPCA -> 433;
            case IGP_M -> 189;
            case INPC -> 188;
            case INCC -> 192;
            case IGP_DI -> 190;
        };
    }

    private static URI validateBaseUri(URI baseUri) {
        Objects.requireNonNull(baseUri, "baseUri");
        String scheme = baseUri.getScheme();
        if (scheme == null
                || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                || baseUri.getHost() == null
                || baseUri.getUserInfo() != null
                || baseUri.getQuery() != null
                || baseUri.getFragment() != null) {
            throw new IllegalArgumentException("URI base BCB/SGS inválida.");
        }

        String normalized = baseUri.toString();
        if (!normalized.endsWith("/")) {
            normalized += "/";
        }
        return URI.create(normalized);
    }

    private static Duration validateTimeout(Duration timeout) {
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout BCB/SGS inválido.");
        }
        return timeout;
    }

    /**
     * Classifica a falha assíncrona. O mesmo limite vale para o HttpClient: se ele vencer
     * a corrida com o {@code future.get}, continua sendo tempo esgotado (#796).
     */
    static BcbSgsEconomicIndexProviderException executionFailure(ExecutionException failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof java.net.http.HttpTimeoutException) {
                return new BcbSgsEconomicIndexProviderException(
                        "BCB/SGS excedeu o tempo limite da consulta.",
                        current);
            }
        }
        Throwable cause = rootCause(failure);
        if (cause instanceof ResponseTooLargeException) {
            return new BcbSgsEconomicIndexProviderException(
                    "Resposta BCB/SGS excede o limite de tamanho.",
                    cause);
        }
        return new BcbSgsEconomicIndexProviderException(
                "Falha de comunicação com BCB/SGS.",
                cause);
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static final class LimitedByteArraySubscriber
            implements HttpResponse.BodySubscriber<byte[]> {

        private final int maxBytes;
        private final ByteArrayOutputStream output;
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private Flow.Subscription subscription;
        private int received;

        private LimitedByteArraySubscriber(int maxBytes) {
            this.maxBytes = maxBytes;
            this.output = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return body;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            if (this.subscription != null) {
                subscription.cancel();
                return;
            }
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (body.isDone()) return;

            for (ByteBuffer buffer : buffers) {
                int size = buffer.remaining();
                if (size > maxBytes - received) {
                    subscription.cancel();
                    body.completeExceptionally(new ResponseTooLargeException());
                    return;
                }

                byte[] chunk = new byte[size];
                buffer.get(chunk);
                output.writeBytes(chunk);
                received += size;
            }
        }

        @Override
        public void onError(Throwable throwable) {
            body.completeExceptionally(throwable);
        }

        @Override
        public void onComplete() {
            body.complete(output.toByteArray());
        }
    }

    private static final class ResponseTooLargeException extends RuntimeException {
    }
}
