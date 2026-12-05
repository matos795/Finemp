package com.finemp.contracts;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Somente metadados financeiros ausentes da cobrança. Valor, direção, parceiro,
 * competência, vencimento e descrição são congelados pela BillingOccurrence.
 */
public record BillingOccurrenceFinancialEntryRequest(
        LocalDate documentDate,
        LocalDate entryDate,
        UUID bankAccountId,
        UUID categoryId,
        UUID resultCenterId,
        String paymentMethod,
        String documentNumber,
        String notes) {
}
