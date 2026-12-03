package com.finemp.inventory;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/inventory/products")
public class InventoryProductController {

    private final InventoryProductService service;

    public InventoryProductController(InventoryProductService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<InventoryProductResponse>> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(actor.getUserAccountId(), companyId, search, active, page, size));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<InventoryProductResponse> find(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID productId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.find(actor.getUserAccountId(), companyId, productId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryProductResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody InventoryProductRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{productId}")
    public InventoryProductResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID productId,
            @Valid @RequestBody InventoryProductRequest request) {
        return service.update(actor.getUserAccountId(), companyId, productId, request);
    }

    @PostMapping("/{productId}/deactivate")
    public InventoryProductResponse deactivate(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID productId,
            @RequestParam long expectedVersion) {
        return service.deactivate(actor.getUserAccountId(), companyId, productId, expectedVersion);
    }
}
