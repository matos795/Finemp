package com.finemp.contracts;

import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Porta de leitura de séries mensais de índices econômicos.
 *
 * <p>Implementações podem usar HTTP, arquivo ou outra origem, mas o domínio de
 * contratos não conhece o mecanismo externo. Meses ausentes permanecem
 * ausentes da resposta; nunca devem ser inventados como zero.</p>
 */
public interface EconomicIndexProvider {

    Response read(Request request);

    record Request(
            EconomicIndexType type,
            YearMonth startInclusive,
            YearMonth endInclusive) {

        public Request {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(startInclusive, "startInclusive");
            Objects.requireNonNull(endInclusive, "endInclusive");

            if (endInclusive.isBefore(startInclusive)) {
                throw new IllegalArgumentException("Intervalo de índice econômico inválido.");
            }
        }

        boolean contains(YearMonth month) {
            return !month.isBefore(startInclusive) && !month.isAfter(endInclusive);
        }
    }

    record Response(
            Request request,
            List<EconomicIndexMonthlyValue> values) {

        public Response {
            Objects.requireNonNull(request, "request");
            values = List.copyOf(Objects.requireNonNull(values, "values"));

            var months = new HashSet<YearMonth>();
            for (var value : values) {
                if (value.type() != request.type()
                        || !request.contains(value.month())
                        || !months.add(value.month())) {
                    throw new IllegalArgumentException("Resposta de índice econômico inválida.");
                }
            }
        }
    }
}
