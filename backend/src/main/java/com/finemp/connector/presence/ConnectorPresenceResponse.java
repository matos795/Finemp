package com.finemp.connector.presence;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

public record ConnectorPresenceResponse(
        Status status,
        Instant lastSeenAt,
        ConnectorPresenceActivity lastActivity,
        Integer protocolVersion) {

    public enum Status {
        ONLINE,
        OFFLINE,
        NEVER_CONNECTED
    }

    static ConnectorPresenceResponse from(
            Optional<ConnectorSourcePresence> presence,
            Instant now,
            Duration onlineWindow) {
        if (presence == null || presence.isEmpty()) {
            return new ConnectorPresenceResponse(
                    Status.NEVER_CONNECTED,
                    null,
                    null,
                    null);
        }
        if (now == null
                || onlineWindow == null
                || onlineWindow.isZero()
                || onlineWindow.isNegative()) {
            throw new IllegalArgumentException("Invalid connector presence window.");
        }

        var value = presence.orElseThrow();
        var cutoff = now.minus(onlineWindow);
        var status = value.lastSeenAt().isBefore(cutoff)
                ? Status.OFFLINE
                : Status.ONLINE;
        return new ConnectorPresenceResponse(
                status,
                value.lastSeenAt(),
                value.lastActivity(),
                value.protocolVersion());
    }
}
