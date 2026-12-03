package com.finemp.contracts;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Valor mensal de um índice econômico lido de uma fonte externa.
 *
 * <p>Não representa entidade persistida e não define precedência entre fontes.</p>
 */
public record EconomicIndexMonthlyValue(
        EconomicIndexType type,
        YearMonth month,
        BigDecimal percent) {

    public EconomicIndexMonthlyValue {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(month, "month");
        Objects.requireNonNull(percent, "percent");
    }
}
