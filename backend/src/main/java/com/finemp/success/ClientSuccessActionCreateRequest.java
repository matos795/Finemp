package com.finemp.success;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record ClientSuccessActionCreateRequest(
        @NotBlank @Size(max = 240) String title,
        @Size(max = 5000) String description,
        @NotBlank @Size(max = 160) String responsible,
        LocalDate startOn,
        LocalDate dueOn,
        @Size(max = 5000) String notes,
        UUID decisionId) {
}
