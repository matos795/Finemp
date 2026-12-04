package com.finemp.closing;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ClosingChecklistCreateRequest(
        @NotBlank String competence,
        @NotBlank @Size(max = 240) String title,
        @Size(max = 160) String responsible,
        @Size(max = 5000) String notes) {
}
