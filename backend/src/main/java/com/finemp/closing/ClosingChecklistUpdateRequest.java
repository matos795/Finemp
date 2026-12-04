package com.finemp.closing;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ClosingChecklistUpdateRequest(
        @NotBlank @Size(max = 240) String title,
        @NotNull ClosingChecklistStatus status,
        @Size(max = 160) String responsible,
        @Size(max = 5000) String notes,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
