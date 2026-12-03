package com.finemp.accounting.classification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DreClassificationCreateRequest(
        @NotBlank @Size(max = 255) String dreClassification,
        @NotBlank @Size(max = 255) String dreOpenClassification,
        @NotBlank @Size(max = 255) String ebitdaClassification) {
}
