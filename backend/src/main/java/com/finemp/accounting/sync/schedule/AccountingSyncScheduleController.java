package com.finemp.accounting.sync.schedule;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounting-sources/{accountingSourceId}/sync-schedule")
public class AccountingSyncScheduleController {

    private final AccountingSyncScheduleConfigurationService service;

    public AccountingSyncScheduleController(AccountingSyncScheduleConfigurationService service) {
        this.service = service;
    }

    @GetMapping
    public AccountingSyncScheduleResponse get(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID accountingSourceId) {
        return service.get(actor.getUserAccountId(), accountingSourceId);
    }

    @PutMapping
    public AccountingSyncScheduleResponse save(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID accountingSourceId,
            @Valid @RequestBody AccountingSyncScheduleRequest request) {
        return service.save(actor.getUserAccountId(), accountingSourceId, request);
    }
}
