package com.finemp.connector.transport;

import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.connector.ConnectorIdentity;
import com.finemp.connector.presence.ConnectorPresenceRecorder;
import com.finemp.connector.work.ConnectorCredentialUnavailableException;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "finemp.connector.protocol", name = "enabled", havingValue = "true")
@RequestMapping("/api/connector/v1/session")
public class ConnectorSessionController {
    private final AccountingSourceRepository sources;
    private final ConnectorPresenceRecorder presence;

    public ConnectorSessionController(
            AccountingSourceRepository sources,
            ConnectorPresenceRecorder presence) {
        this.sources = sources;
        this.presence = presence;
    }

    @GetMapping
    public ResponseEntity<ConnectorSession> session(@AuthenticationPrincipal ConnectorIdentity identity) {
        var source = sources.findForReadingById(identity.accountingSourceId())
                .orElseThrow(ConnectorCredentialUnavailableException::new);
        if (source.getType() != AccountingSourceType.QUESTOR || !source.isActive()) {
            throw new ConnectorCredentialUnavailableException();
        }

        presence.poll(identity.accountingSourceId());

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Pragma", "no-cache")
                .body(new ConnectorSession(
                        identity.credentialId(),
                        identity.accountingFirmId(),
                        identity.accountingSourceId(),
                        identity.version(),
                        source.getCompany().getId(),
                        source.getType(),
                        source.getExternalReference(),
                        source.getCompany().getCnpj()));
    }

    public record ConnectorSession(
            UUID credentialId,
            UUID accountingFirmId,
            UUID accountingSourceId,
            long credentialVersion,
            UUID companyId,
            AccountingSourceType sourceType,
            String externalCompanyReference,
            String expectedCompanyCnpj) { }
}
