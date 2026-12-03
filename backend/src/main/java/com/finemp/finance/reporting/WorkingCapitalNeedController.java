package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/working-capital")
public class WorkingCapitalNeedController {

    private final WorkingCapitalNeedService reports;

    public WorkingCapitalNeedController(WorkingCapitalNeedService reports) {
        this.reports = reports;
    }

    @GetMapping
    public ResponseEntity<WorkingCapitalNeedCalculator.Result> report(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(defaultValue = "3") int baseMonths) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reports.report(actor.getUserAccountId(), companyId, asOf, baseMonths));
    }
}
