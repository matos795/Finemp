package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ManagerialBalanceAdjustmentResponse(
        UUID id,
        ManagerialBalanceAdjustmentGroup group,
        String description,
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount,
        LocalDate validFrom,
        LocalDate validUntil,
        boolean active,
        long version) {

    static ManagerialBalanceAdjustmentResponse from(ManagerialBalanceAdjustment row) {
        return new ManagerialBalanceAdjustmentResponse(
                row.getId(),
                row.getGroup(),
                row.getDescription(),
                row.getAmount(),
                row.getValidFrom(),
                row.getValidUntil(),
                row.isActive(),
                row.getVersion());
    }
}
