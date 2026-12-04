package com.finemp.contracts;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;

public final class BcbSgsEconomicIndexProvider implements EconomicIndexProvider {

    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(12);
    static final int DEFAULT_MAX_RESPONSE_BYTES = 1_048_576;

    private static final DateTimeFormatter BCB_DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu");

    private final URI baseUri;
    private final Duration timeout;
    private final int maxResponseBytes;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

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
        this.objectMapper = new ObjectMapper();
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

        try {
            var response = httpClient.send(
                    httpRequest,
                    HttpResponse.BodyHandlers.ofInputStream());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                closeQuietly(response.body());
                throw new BcbSgsEconomicIndexProviderException(
                        "BCB/SGS respondeu HTTP " + response.statusCode() + ".");
            }

            byte[] body;
            try (InputStream stream = response.body()) {
                body = stream.readNBytes(maxResponseBytes + 1);
            }
            if (body.length > maxResponseBytes) {
                throw new BcbSgsEconomicIndexProviderException(
                        "Resposta BCB/SGS excede o limite de tamanho.");
            }

            return parse(request, body);
        } catch (HttpTimeoutException timeoutFailure) {
            throw new BcbSgsEconomicIndexProviderException(
                    "BCB/SGS excedeu o tempo limite da consulta.",
                    timeoutFailure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BcbSgsEconomicIndexProviderException(
                    "Consulta BCB/SGS interrompida.",
                    interrupted);
        } catch (IOException ioFailure) {
            throw new BcbSgsEconomicIndexProviderException(
                    "Falha de comunicação com BCB/SGS.",
                    ioFailure);
        }
    }

    private Response parse(Request request, byte[] body) {
        final JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (IOException invalidJson) {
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

    private static void closeQuietly(InputStream stream) {
        if (stream == null) return;
        try {
            stream.close();
        } catch (IOException ignored) {
            // A resposta já será tratada pelo status HTTP; não mascarar esse erro.
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

