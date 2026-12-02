package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import com.finemp.finance.category.OperationalDreLine;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/financial-reports/operational-dre")
@ConditionalOnProperty(prefix="finemp.finance.operational-dre",name="enabled",havingValue="true")
public class OperationalDreController {
    private final OperationalDreMonthlyReadService reports;
    private final OperationalDreEffectReadService effects;
    private final OperationalDreStatementService statements;
    public OperationalDreController(OperationalDreMonthlyReadService reports,OperationalDreEffectReadService effects,OperationalDreStatementService statements){
        this.reports=reports;this.effects=effects;this.statements=statements;
    }
    /** DRE do período pronta para exibir: colunas, total, média, AV%, margens e categorias (#666). */
    @GetMapping("/statement") public ResponseEntity<OperationalDreStatementService.Report> statement(@AuthenticationPrincipal UserAccountPrincipal actor,@PathVariable UUID companyId,
            @RequestParam int year,@RequestParam(defaultValue="1") int fromMonth,@RequestParam(defaultValue="12") int toMonth,
            @RequestParam(defaultValue="MONTH") OperationalDreStatementService.View view,@RequestParam(required=false) UUID resultCenterId){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(statements.report(actor.getUserAccountId(),companyId,year,fromMonth,toMonth,view,resultCenterId));
    }
    @GetMapping("/effects") public ResponseEntity<OperationalDreEffectReadService.Result> effects(@AuthenticationPrincipal UserAccountPrincipal actor,@PathVariable UUID companyId,
            @RequestParam String month,@RequestParam(required=false) OperationalDreLine line,@RequestParam(required=false) UUID resultCenterId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(effects.list(actor.getUserAccountId(),companyId,month,line,resultCenterId,page,size));
    }
    @GetMapping public ResponseEntity<OperationalDreMonthlyReadService.Report> report(@AuthenticationPrincipal UserAccountPrincipal actor,@PathVariable UUID companyId,@RequestParam String month){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reports.report(actor.getUserAccountId(),companyId,month));
    }
}
