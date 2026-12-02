package com.finemp.connector.work;

import com.finemp.connector.ConnectorIdentity;
import com.finemp.connector.presence.ConnectorPresenceRecorder;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "finemp.connector.protocol", name = "enabled", havingValue = "true")
@RequestMapping("/api/connector/v1/work")
public class ConnectorWorkController {
    private final ConnectorWorkService service;
    private final ConnectorPresenceRecorder presence;

    public ConnectorWorkController(
            ConnectorWorkService service,
            ConnectorPresenceRecorder presence) {
        this.service = service;
        this.presence = presence;
    }
    @PostMapping("/claim")
    public ResponseEntity<ConnectorWorkResponse> claim(@AuthenticationPrincipal ConnectorIdentity identity) {
        var work = service.claim(identity);
        work.ifPresent(value -> presence.sync(identity.accountingSourceId()));
        return work.map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }
    @PostMapping("/{attemptId}/heartbeat")
    public ResponseEntity<ConnectorLeaseResponse> renew(@AuthenticationPrincipal ConnectorIdentity identity, @PathVariable UUID attemptId) {
        var lease = service.renew(identity, attemptId);
        presence.sync(identity.accountingSourceId());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(lease);
    }
}
