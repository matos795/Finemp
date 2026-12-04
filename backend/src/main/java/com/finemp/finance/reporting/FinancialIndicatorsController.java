package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/financial-indicators")
@ConditionalOnProperty(prefix = "finemp.finance.operational-dre", name = "enabled", havingValue = "true")
public class FinancialIndicatorsController {

    private final FinancialIndicatorsReadService service;

    public FinancialIndicatorsController(FinancialIndicatorsReadService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<FinancialIndicatorsReadService.Report> report(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam int year,
            @RequestParam(defaultValue = "12") int throughMonth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.report(actor.getUserAccountId(), companyId, year, throughMonth));
    }
}
