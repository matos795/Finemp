package com.finemp.accounting.canonical.v2;

import java.math.BigDecimal;

public record CanonicalTrialBalanceRow(
        String sourceAccountId,
        BigDecimal openingBalance,
        BigDecimal debitTotal,
        BigDecimal creditTotal,
        BigDecimal movement,
        BigDecimal closingBalance) {
}
