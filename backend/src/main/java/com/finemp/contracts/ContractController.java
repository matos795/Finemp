package com.finemp.contracts;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/contracts")
public class ContractController {

    private final ContractService service;
    private final BillingOccurrenceService billingOccurrences;
    private final ContractAdjustmentService adjustments;

    public ContractController(
            ContractService service,
            BillingOccurrenceService billingOccurrences,
            ContractAdjustmentService adjustments) {
        this.adjustments = adjustments;
        this.service = service;
        this.billingOccurrences = billingOccurrences;
    }

    @GetMapping
    public PagedResponse<ContractResponse> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        return service.list(
                actor.getUserAccountId(),
                companyId,
                search,
                active,
                page,
                size);
    }

    @GetMapping("/billing-occurrences")
    public ResponseEntity<BillingOccurrenceService.Report> billingOccurrences(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam String competence,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        var report = billingOccurrences.report(
                actor.getUserAccountId(),
                companyId,
                competence(competence),
                page,
                size);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(report);
    }

    @PostMapping("/billing-occurrences/generations")
    public BillingOccurrenceService.Generation generateBillingOccurrences(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestBody BillingGenerationRequest request) {

        if (request == null || request.targetCompetence() == null) {
            throw new IllegalArgumentException("Competência de faturamento inválida.");
        }
        return billingOccurrences.generate(
                actor.getUserAccountId(),
                companyId,
                competence(request.targetCompetence()));
    }

    public record BillingGenerationRequest(String targetCompetence) { }

    private static YearMonth competence(String value) {
        try {
            return YearMonth.parse(value);
        } catch (java.time.format.DateTimeParseException exception) {
            throw new IllegalArgumentException("Competência de faturamento inválida.", exception);
        }
    }

    @GetMapping("/partners")
    public PagedResponse<ContractPartnerOptionResponse> partnerOptions(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        return service.listPartnerOptions(
                actor.getUserAccountId(),
                companyId,
                search,
                page,
                size);
    }

    @GetMapping("/{contractId}")
    public ContractResponse find(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId) {

        return service.find(actor.getUserAccountId(), companyId, contractId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContractResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody ContractRequest request) {

        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{contractId}")
    public ContractResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId,
            @Valid @RequestBody ContractRequest request) {

        return service.update(
                actor.getUserAccountId(),
                companyId,
                contractId,
                request);
    }

    @PostMapping("/{contractId}/closure")
    public ContractResponse close(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId,
            @Valid @RequestBody ContractClosureRequest request) {

        return service.close(actor.getUserAccountId(), companyId, contractId, request);
    }

    @DeleteMapping("/{contractId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId,
            @RequestParam long expectedVersion) {

        service.delete(actor.getUserAccountId(), companyId, contractId, expectedVersion);
    }

    @GetMapping("/{contractId}/adjustments")
    public java.util.List<ContractAdjustmentResponse> adjustments(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId) {

        return adjustments.history(actor.getUserAccountId(), companyId, contractId);
    }

    @PostMapping("/{contractId}/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public ContractAdjustmentResponse applyAdjustment(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID contractId,
            @RequestBody ContractAdjustmentRequest request) {

        return adjustments.apply(actor.getUserAccountId(), companyId, contractId, request);
    }
}
