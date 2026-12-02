package com.finemp.connector.presence;

import com.finemp.security.UserAccountPrincipal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(prefix = "finemp.connector", name = "enabled", havingValue = "true")
@RequestMapping("/api/admin/accounting-firms/{firmId}/accounting-sources/{sourceId}/connector-presence")
public class ConnectorPresenceController {
    private final ConnectorPresenceService service;

    public ConnectorPresenceController(ConnectorPresenceService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ConnectorPresenceResponse> get(
            @AuthenticationPrincipal UserAccountPrincipal user,
            @PathVariable UUID firmId,
            @PathVariable UUID sourceId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Pragma", "no-cache")
                .body(service.get(user.getUserAccountId(), firmId, sourceId));
    }
}
