package com.finemp.accounting.classification;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.List;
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

    @GetMapping
    public List<DreClassificationResponse> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(required = false) Boolean active) {
        return service.list(actor.getUserAccountId(), companyId, active);
    }

    @PostMapping
    public DreClassificationResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody DreClassificationCreateRequest request) {
        return service.createOrGet(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{classificationId}")
    public DreClassificationResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID classificationId,
            @Valid @RequestBody DreClassificationUpdateRequest request) {
        return service.update(actor.getUserAccountId(), companyId, classificationId, request);
    }

    @PostMapping("/{classificationId}/deactivate")
    public DreClassificationResponse deactivate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID classificationId,
            @RequestParam long expectedVersion) {
        return service.setActive(actor.getUserAccountId(), companyId, classificationId, expectedVersion, false);
    }

    @PostMapping("/{classificationId}/activate")
    public DreClassificationResponse activate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID classificationId,
            @RequestParam long expectedVersion) {
        return service.setActive(actor.getUserAccountId(), companyId, classificationId, expectedVersion, true);
    }
}
