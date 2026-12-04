package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/working-capital-cycle")
public class WorkingCapitalCycleController {

    private final WorkingCapitalCycleService reports;
    private final WorkingCapitalCycleEvolutionService evolution;

    public WorkingCapitalCycleController(
            WorkingCapitalCycleService reports,
            WorkingCapitalCycleEvolutionService evolution) {
        this.reports = reports;
        this.evolution = evolution;
    }

    @GetMapping
    public ResponseEntity<WorkingCapitalCycleService.Report> report(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) BigDecimal inventoryDays) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reports.report(
                        actor.getUserAccountId(),
                        companyId,
                        from,
                        to,
                        inventoryDays));
    }
    @GetMapping("/evolution")
    public ResponseEntity<WorkingCapitalCycleEvolutionService.Report> evolution(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam String fromMonth,
            @RequestParam String toMonth,
            @RequestParam(required = false) BigDecimal inventoryDays) {

        YearMonth from;
        YearMonth to;
        try {
            from = YearMonth.parse(fromMonth);
            to = YearMonth.parse(toMonth);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Período da evolução do ciclo financeiro inválido.", exception);
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(evolution.report(
                        actor.getUserAccountId(),
                        companyId,
                        from,
                        to,
                        inventoryDays));
    }
}
