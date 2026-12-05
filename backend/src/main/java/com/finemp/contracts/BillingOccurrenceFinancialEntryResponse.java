package com.finemp.contracts;

import java.util.UUID;

public record BillingOccurrenceFinancialEntryResponse(
        UUID occurrenceId,
        UUID financialEntryId) {
}
