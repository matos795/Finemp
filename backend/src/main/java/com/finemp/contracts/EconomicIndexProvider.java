package com.finemp.contracts;

import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * Porta de leitura de séries mensais de índices econômicos.
 *
 * <p>Implementações podem usar HTTP, arquivo ou outra origem, mas o domínio de
 * contratos não conhece o mecanismo externo. Meses ausentes permanecem
 * ausentes da lista; nunca devem ser inventados como zero.</p>
 */
public interface EconomicIndexProvider {

    List<EconomicIndexMonthlyValue> read(Request request);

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
    }
}
