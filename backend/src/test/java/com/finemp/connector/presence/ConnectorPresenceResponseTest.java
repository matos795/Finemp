package com.finemp.connector.presence;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import com.finemp.accounting.sync.execution.SyncRetryPolicy;
import org.junit.jupiter.api.Test;

class ConnectorPresenceResponseTest {
    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");
    private final Duration window = Duration.ofMinutes(2);

    @Test
    void shouldDistinguishNeverConnectedOnlineBoundaryAndOfflineWithoutPersistedBoolean() {
        assertThat(ConnectorPresenceResponse.from(Optional.empty(), now, window))
                .isEqualTo(new ConnectorPresenceResponse(
                        ConnectorPresenceResponse.Status.NEVER_CONNECTED,
                        null,
                        null,
                        null));

        var source = UUID.randomUUID();
        var atBoundary = new ConnectorSourcePresence(
                source,
                now.minus(window),
                ConnectorPresenceActivity.POLL,
                1);
        assertThat(ConnectorPresenceResponse.from(Optional.of(atBoundary), now, window).status())
                .isEqualTo(ConnectorPresenceResponse.Status.ONLINE);

        var offline = new ConnectorSourcePresence(
                source,
                now.minus(window).minusMillis(1),
                ConnectorPresenceActivity.SYNC,
                1);
        var response = ConnectorPresenceResponse.from(Optional.of(offline), now, window);
        assertThat(response.status()).isEqualTo(ConnectorPresenceResponse.Status.OFFLINE);
        assertThat(response.lastSeenAt()).isEqualTo(offline.lastSeenAt());
        assertThat(response.lastActivity()).isEqualTo(ConnectorPresenceActivity.SYNC);
        assertThat(response.protocolVersion()).isEqualTo(1);
    }

    @Test
    void shouldDeriveOnlineWindowFromConfiguredHeartbeatAndMaximumPollCadence() {
        assertThat(ConnectorPresenceService.onlineWindow(
                new SyncRetryPolicy(3, 300, 30, 300)))
                .isEqualTo(Duration.ofSeconds(160));
        assertThat(ConnectorPresenceService.onlineWindow(
                new SyncRetryPolicy(3, 600, 30, 300)))
                .isEqualTo(Duration.ofSeconds(260));
        assertThat(ConnectorPresenceService.onlineWindow(
                new SyncRetryPolicy(3, 3600, 30, 300)))
                .isEqualTo(Duration.ofSeconds(1260));
    }

    @Test
    void shouldRejectInvalidOnlineWindow() {
        var presence = Optional.of(new ConnectorSourcePresence(
                UUID.randomUUID(),
                now,
                ConnectorPresenceActivity.POLL,
                1));

        assertThatThrownBy(() -> ConnectorPresenceResponse.from(
                presence,
                now,
                Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
