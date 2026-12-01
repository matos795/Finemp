package com.finemp.accounting.v2read;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Períodos de Balancete publicados por uma fonte (#557). Cada item é um snapshot
 * exato da origem; o FINEMP não soma, recorta nem deriva períodos a partir deles.
 */
public record AccountingTrialBalancePeriodsResponse(UUID accountingSourceId, List<Period> items) {

    public record Period(LocalDate startDate, LocalDate endDate) {}
}
