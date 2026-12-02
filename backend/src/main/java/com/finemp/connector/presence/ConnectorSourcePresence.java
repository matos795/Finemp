package com.finemp.connector.presence;

import java.time.Instant;
import java.util.UUID;

public record ConnectorSourcePresence(
        UUID accountingSourceId,
        Instant lastSeenAt,
        ConnectorPresenceActivity lastActivity,
        int protocolVersion) {
}
