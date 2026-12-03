package com.finemp.inventory;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/inventory/adjustments")
public class InventoryAdjustmentController {

    private final InventoryAdjustmentService service;

    public InventoryAdjustmentController(InventoryAdjustmentService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<InventoryAdjustmentResponse>> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(actor.getUserAccountId(), companyId, productId, from, to, page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryAdjustmentResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody InventoryAdjustmentRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{adjustmentId}")
    public InventoryAdjustmentResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @Valid @RequestBody InventoryAdjustmentRequest request) {
        return service.update(actor.getUserAccountId(), companyId, adjustmentId, request);
    }

    @DeleteMapping("/{adjustmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID adjustmentId,
            @RequestParam long expectedVersion) {
        service.delete(actor.getUserAccountId(), companyId, adjustmentId, expectedVersion);
    }
}
