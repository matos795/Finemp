package com.finemp.finance.reconciliation;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Volta para pendente um movimento ignorado (#670), no padrão de `settlement-reversals`. */
@RestController
@RequestMapping("/api/companies/{companyId}/statement-items/{statementId}/ignore-reversals")
@ConditionalOnProperty(prefix="finemp.finance.statement-actions",name="enabled",havingValue="true")
public class StatementIgnoreReversalController {
    private final StatementIgnoreCommandService commands;private final StatementIgnoreJsonDecoder decoder;
    public StatementIgnoreReversalController(StatementIgnoreCommandService commands,StatementIgnoreJsonDecoder decoder){this.commands=commands;this.decoder=decoder;}
    @PostMapping(consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<StatementIgnoreCommandService.Receipt> reverse(@AuthenticationPrincipal UserAccountPrincipal actor,@PathVariable UUID companyId,@PathVariable UUID statementId,@RequestHeader("Idempotency-Key") UUID command,@RequestBody byte[] body){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(commands.reverse(actor.getUserAccountId(),companyId,command,statementId,decoder.decode(body)));
    }
}
