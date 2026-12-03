package com.finemp.accounting.classification;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/dre-classifications")
public class CompanyDreClassificationController {

    private final DreClassificationCatalogService service;

    public CompanyDreClassificationController(DreClassificationCatalogService service) {
        this.service = service;
    }

    @PostMapping
    public DreClassificationResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody DreClassificationCreateRequest request) {
        return service.createOrGet(actor.getUserAccountId(), companyId, request);
    }
}
