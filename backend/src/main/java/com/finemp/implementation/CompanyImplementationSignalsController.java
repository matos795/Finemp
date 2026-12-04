package com.finemp.implementation;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/implementation/signals")
public class CompanyImplementationSignalsController {

    private final CompanyImplementationSignalsService service;

    public CompanyImplementationSignalsController(CompanyImplementationSignalsService service) {
        this.service = service;
    }

    @GetMapping
    public CompanyImplementationSignalsResponse read(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId) {
        return service.read(actor.getUserAccountId(), companyId);
    }
}
