package com.finemp.finance.reporting;

import com.finemp.security.UserAccountPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/managerial-balance/adjustments")
public class ManagerialBalanceAdjustmentController {

    private final ManagerialBalanceAdjustmentService service;

    public ManagerialBalanceAdjustmentController(ManagerialBalanceAdjustmentService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ManagerialBalanceAdjustmentResponse>> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(actor.getUserAccountId(), companyId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ManagerialBalanceAdjustmentResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestBody ManagerialBalanceAdjustmentRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{adjustmentId}")
    public ManagerialBalanceAdjustmentResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @RequestBody ManagerialBalanceAdjustmentRequest request) {
        return service.update(actor.getUserAccountId(), companyId, adjustmentId, request);
    }

    @PostMapping("/{adjustmentId}/deactivate")
    public ManagerialBalanceAdjustmentResponse deactivate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @RequestParam long expectedVersion) {
        return service.deactivate(actor.getUserAccountId(), companyId, adjustmentId, expectedVersion);
    }
}
