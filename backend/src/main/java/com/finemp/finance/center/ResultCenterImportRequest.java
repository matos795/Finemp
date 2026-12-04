package com.finemp.finance.center;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ResultCenterImportRequest(
        @NotEmpty @Size(max = 500) List<@Valid ResultCenterImportRow> rows) {
}
