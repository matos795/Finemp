package com.finemp.accounting.canonical.v2;

import java.time.LocalDate;
import java.util.List;

public record CanonicalTrialBalanceSnapshot(
        LocalDate startDate,
        LocalDate endDate,
        List<CanonicalTrialBalanceRow> rows) {

    public CanonicalTrialBalanceSnapshot {
        rows = rows == null ? null : List.copyOf(rows);
    }
}
