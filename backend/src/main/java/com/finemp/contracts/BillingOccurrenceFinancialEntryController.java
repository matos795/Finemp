package com.finemp.contracts;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(
        prefix = "finemp.finance.entries",
        name = {"enabled", "commands.enabled"},
        havingValue = "true")
@RequestMapping("/api/companies/{companyId}/contracts/billing-occurrences")
public class BillingOccurrenceFinancialEntryController {

    private final BillingOccurrenceFinancialEntryService service;

    public BillingOccurrenceFinancialEntryController(
            BillingOccurrenceFinancialEntryService service) {
        this.service = service;
    }

    @PostMapping("/{occurrenceId}/financial-entry")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingOccurrenceFinancialEntryResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID occurrenceId,
            @RequestHeader("Idempotency-Key") UUID commandId,
            @RequestBody BillingOccurrenceFinancialEntryRequest request) {
        return service.create(
                actor.getUserAccountId(),
                companyId,
                occurrenceId,
                commandId,
                request);
    }
}
