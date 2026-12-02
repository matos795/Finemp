package com.finemp.connector.presence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class ConnectorPresenceRecorderTest {

    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Test
    void databasePresenceFailureMustNotFailTheConnectorProtocol() {
        var store = mock(ConnectorPresenceStore.class);
        var source = UUID.randomUUID();
        doThrow(new DataAccessResourceFailureException("synthetic"))
                .when(store)
                .markSeen(source, ConnectorPresenceActivity.POLL, 1, now);

        var recorder = new ConnectorPresenceRecorder(store, clock);

        assertThatCode(() -> recorder.poll(source)).doesNotThrowAnyException();
    }

    @Test
    void programmingErrorsAreNotHiddenAsTelemetryFailures() {
        var store = mock(ConnectorPresenceStore.class);
        var source = UUID.randomUUID();
        doThrow(new IllegalArgumentException("synthetic bug"))
                .when(store)
                .markSeen(source, ConnectorPresenceActivity.SYNC, 1, now);

        var recorder = new ConnectorPresenceRecorder(store, clock);

        assertThatThrownBy(() -> recorder.sync(source))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
