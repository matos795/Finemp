package com.finemp.finance.reporting.balance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ManagerialBalanceAdjustmentRequest(
        @NotBlank @Size(min = 2, max = 160) String description,
        @NotNull ManagerialBalanceAdjustmentGroup group,
        @NotBlank String amount,
        @NotNull LocalDate validFrom,
        LocalDate validUntil,
        Long expectedVersion) {
}
