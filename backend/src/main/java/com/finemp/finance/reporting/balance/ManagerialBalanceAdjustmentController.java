package com.finemp.finance.reporting.balance;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/managerial-balance/adjustments")
public class ManagerialBalanceAdjustmentController {

    private final ManagerialBalanceAdjustmentService service;

    public ManagerialBalanceAdjustmentController(
            ManagerialBalanceAdjustmentService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ManagerialBalanceAdjustmentResponse>> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) LocalDate asOf) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(actor.getUserAccountId(), companyId, active, asOf));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ManagerialBalanceAdjustmentResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody ManagerialBalanceAdjustmentRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{adjustmentId}")
    public ManagerialBalanceAdjustmentResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @Valid @RequestBody ManagerialBalanceAdjustmentRequest request) {
        return service.update(actor.getUserAccountId(), companyId, adjustmentId, request);
    }

    @PostMapping("/{adjustmentId}/deactivate")
    public ManagerialBalanceAdjustmentResponse deactivate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @RequestParam long expectedVersion) {
        return service.setActive(
                actor.getUserAccountId(),
                companyId,
                adjustmentId,
                expectedVersion,
                false);
    }

    @PostMapping("/{adjustmentId}/activate")
    public ManagerialBalanceAdjustmentResponse activate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @RequestParam long expectedVersion) {
        return service.setActive(
                actor.getUserAccountId(),
                companyId,
                adjustmentId,
                expectedVersion,
                true);
    }
}
