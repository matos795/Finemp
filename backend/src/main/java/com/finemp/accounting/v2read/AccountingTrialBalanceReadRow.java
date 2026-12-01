package com.finemp.accounting.v2read;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountingTrialBalanceReadRow(
        String sourceAccountId,
        UUID accountId,
        String classificationCode,
        String description,
        String accountType,
        BigDecimal openingBalance,
        BigDecimal debitTotal,
        BigDecimal creditTotal,
        BigDecimal movement,
        BigDecimal closingBalance) {
}
