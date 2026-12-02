package com.finemp.connector.presence;

import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "finemp.connector.protocol", name = "enabled", havingValue = "true")
public class ConnectorPresenceRecorder {
    private static final System.Logger LOGGER =
            System.getLogger(ConnectorPresenceRecorder.class.getName());
    public static final int PROTOCOL_VERSION = 1;

    private final ConnectorPresenceStore store;
    private final Clock clock;

    public ConnectorPresenceRecorder(
            ConnectorPresenceStore store,
            @Qualifier("identityClock") Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public void poll(UUID accountingSourceId) {
        record(accountingSourceId, ConnectorPresenceActivity.POLL);
    }

    public void sync(UUID accountingSourceId) {
        record(accountingSourceId, ConnectorPresenceActivity.SYNC);
    }

    private void record(UUID accountingSourceId, ConnectorPresenceActivity activity) {
        try {
            store.markSeen(
                    accountingSourceId,
                    activity,
                    PROTOCOL_VERSION,
                    clock.instant());
        } catch (DataAccessException unavailable) {
            // Presence is operational telemetry. It must never turn an otherwise valid
            // Connector protocol request into a failure or expose database diagnostics.
            LOGGER.log(System.Logger.Level.WARNING, "FINEMP Connector presence unavailable.");
        }
    }
}
