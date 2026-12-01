package com.finemp.accounting.v2read;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AccountingTrialBalancePageResponse(
        UUID accountingSourceId,
        LocalDate startDate,
        LocalDate endDate,
        Availability availability,
        List<Item> items,
        int page,
        int size,
        long totalItems,
        int totalPages) {

    public enum Availability {
        AVAILABLE,
        NOT_PUBLISHED
    }

    public record Item(
            String sourceAccountId,
            UUID accountId,
            String classificationCode,
            String description,
            String accountType,
            String openingBalance,
            String debitTotal,
            String creditTotal,
            String movement,
            String closingBalance) {

        static Item from(AccountingTrialBalanceReadRow row) {
            return new Item(
                    row.sourceAccountId(),
                    row.accountId(),
                    row.classificationCode(),
                    row.description(),
                    row.accountType(),
                    exact(row.openingBalance()),
                    exact(row.debitTotal()),
                    exact(row.creditTotal()),
                    exact(row.movement()),
                    exact(row.closingBalance()));
        }
    }

    public AccountingTrialBalancePageResponse {
        items = List.copyOf(items);
    }

    private static String exact(BigDecimal value) {
        return value.setScale(4, RoundingMode.UNNECESSARY).toPlainString();
    }
}
