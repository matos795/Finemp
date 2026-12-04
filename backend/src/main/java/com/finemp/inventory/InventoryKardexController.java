package com.finemp.inventory;

import com.finemp.security.UserAccountPrincipal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/inventory/kardex")
public class InventoryKardexController {

    private final InventoryKardexReadService service;

    public InventoryKardexController(InventoryKardexReadService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<InventoryKardexResponse> read(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) InventoryKardexOrigin origin,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.read(actor.getUserAccountId(), companyId, productId, from, to, origin, page, size));
    }
}
