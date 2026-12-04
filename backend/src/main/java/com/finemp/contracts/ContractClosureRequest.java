package com.finemp.contracts;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;

public record ContractClosureRequest(
        @NotNull LocalDate closureDate,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
