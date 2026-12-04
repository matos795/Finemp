package com.finemp.finance.center;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResultCenterImportRow(
        @NotBlank @Size(max = 100) String code,
        @NotBlank @Size(min = 2, max = 80) String name,
        @NotNull ResultCenterType type) {
}
