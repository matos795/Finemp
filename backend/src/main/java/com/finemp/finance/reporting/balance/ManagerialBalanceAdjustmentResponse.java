package com.finemp.finance.reporting.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ManagerialBalanceAdjustmentResponse(
        UUID id,
        String description,
        ManagerialBalanceAdjustmentGroup group,
        String amount,
        LocalDate validFrom,
        LocalDate validUntil,
        boolean active,
        long version) {

    static ManagerialBalanceAdjustmentResponse from(ManagerialBalanceAdjustment adjustment) {
        return new ManagerialBalanceAdjustmentResponse(
                adjustment.getId(),
                adjustment.getDescription(),
                adjustment.getGroup(),
                money(adjustment.getAmount()),
                adjustment.getValidFrom(),
                adjustment.getValidUntil(),
                adjustment.isActive(),
                adjustment.getVersion());
    }

    private static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }
}
