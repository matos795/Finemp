package com.finemp.contracts;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ContractAdjustmentResponse(
        UUID id,
        UUID contractId,
        LocalDate adjustmentDate,
        EconomicIndexType indexType,
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal percent,
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal fromAmount,
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal toAmount,
        Instant appliedAt) {

    static ContractAdjustmentResponse from(ContractAdjustment adjustment) {
        return new ContractAdjustmentResponse(
                adjustment.getId(),
                adjustment.getContractId(),
                adjustment.getAdjustmentDate(),
                adjustment.getIndexType(),
                adjustment.getPercent(),
                adjustment.getFromAmount(),
                adjustment.getToAmount(),
                adjustment.getAppliedAt());
    }
}
