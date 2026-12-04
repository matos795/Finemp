package com.finemp.finance.partner;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BusinessPartnerImportRequest(
        @NotEmpty @Size(max = 500) List<@Valid BusinessPartnerImportRow> rows) {
}
