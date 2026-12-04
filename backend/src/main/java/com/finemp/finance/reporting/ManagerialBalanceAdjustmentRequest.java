package com.finemp.finance.reporting;

import java.time.LocalDate;

public record ManagerialBalanceAdjustmentRequest(
        ManagerialBalanceAdjustmentGroup group,
        String description,
        String amount,
        LocalDate validFrom,
        LocalDate validUntil,
        Long expectedVersion) {
}
