package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Fluxo de caixa › Fluxo mensal: demonstrativo pronto para exibição (#664). */
@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/monthly-cash-flow")
@ConditionalOnProperty(prefix="finemp.finance.monthly-cash",name="enabled",havingValue="true")
public class MonthlyCashFlowStatementController {
    private final MonthlyCashFlowStatementService statements;

    public MonthlyCashFlowStatementController(MonthlyCashFlowStatementService statements) {
        this.statements=statements;
    }

    @GetMapping
    public ResponseEntity<MonthlyCashFlowStatementService.Report> report(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam int year,
            @RequestParam(defaultValue="1") int fromMonth,
            @RequestParam(defaultValue="12") int toMonth,
            @RequestParam(defaultValue="REALIZED") MonthlyCashFlowStatementService.Mode mode,
            @RequestParam(defaultValue="MONTH") MonthlyCashFlowStatementService.View view,
            @RequestParam(required=false) UUID resultCenterId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(statements.report(actor.getUserAccountId(),companyId,year,fromMonth,toMonth,mode,view,resultCenterId));
    }
}
