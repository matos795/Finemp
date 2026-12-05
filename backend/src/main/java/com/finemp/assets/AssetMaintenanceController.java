package com.finemp.assets;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/assets/{assetId}/maintenances")
public class AssetMaintenanceController {

    private final AssetMaintenanceService service;

    public AssetMaintenanceController(AssetMaintenanceService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<AssetMaintenanceResponse>> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID assetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(actor.getUserAccountId(), companyId, assetId, page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AssetMaintenanceResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID assetId,
            @RequestBody AssetMaintenanceRequest request) {
        return service.create(actor.getUserAccountId(), companyId, assetId, request);
    }

    @PutMapping("/{maintenanceId}")
    public AssetMaintenanceResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID assetId,
            @PathVariable UUID maintenanceId,
            @RequestBody AssetMaintenanceRequest request) {
        return service.update(
                actor.getUserAccountId(),
                companyId,
                assetId,
                maintenanceId,
                request);
    }
}
