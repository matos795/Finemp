package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/working-capital-settings")
public class WorkingCapitalSettingsController {

    private final WorkingCapitalSettingsService settings;

    public WorkingCapitalSettingsController(WorkingCapitalSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public ResponseEntity<WorkingCapitalSettingsService.Response> read(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(settings.read(actor.getUserAccountId(), companyId));
    }

    @PutMapping
    public ResponseEntity<WorkingCapitalSettingsService.Response> update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestBody WorkingCapitalSettingsService.Request request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(settings.update(actor.getUserAccountId(), companyId, request));
    }
}
