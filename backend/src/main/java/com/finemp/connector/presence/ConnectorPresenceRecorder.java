package com.finemp.connector.presence;

import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "finemp.connector.protocol", name = "enabled", havingValue = "true")
public class ConnectorPresenceRecorder {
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
        store.markSeen(
                accountingSourceId,
                ConnectorPresenceActivity.POLL,
                PROTOCOL_VERSION,
                clock.instant());
    }

    public void sync(UUID accountingSourceId) {
        store.markSeen(
                accountingSourceId,
                ConnectorPresenceActivity.SYNC,
                PROTOCOL_VERSION,
                clock.instant());
    }
}
