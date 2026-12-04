package com.finemp.success;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ClosingDecisionCreateRequest(
        @NotNull LocalDate decisionOn,
        @NotBlank @Size(max = 500) String objective,
        @Size(max = 160) String responsible,
        LocalDate startOn,
        LocalDate endOn,
        @Size(max = 5000) String notes) {
}
