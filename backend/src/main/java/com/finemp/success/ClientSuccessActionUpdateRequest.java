package com.finemp.success;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record ClientSuccessActionUpdateRequest(
        @NotBlank @Size(max = 240) String title,
        @Size(max = 5000) String description,
        @NotBlank @Size(max = 160) String responsible,
        @NotNull ClientSuccessActionStatus status,
        LocalDate startOn,
        LocalDate dueOn,
        @Size(max = 5000) String notes,
        UUID decisionId,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
