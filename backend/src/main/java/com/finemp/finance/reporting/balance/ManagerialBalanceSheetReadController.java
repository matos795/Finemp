package com.finemp.finance.reporting.balance;

import com.finemp.security.UserAccountPrincipal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/managerial-balance-sheet")
public class ManagerialBalanceSheetReadController {

    private final ManagerialBalanceSheetReadService service;

    public ManagerialBalanceSheetReadController(
            ManagerialBalanceSheetReadService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ManagerialBalanceSheetReadService.Report> report(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam LocalDate asOf) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.report(actor.getUserAccountId(), companyId, asOf));
    }
}
