package com.finemp.connector.presence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ConnectorPresenceStore {
    static final int WRITE_THROTTLE_SECONDS = 30;

    private final JdbcTemplate jdbc;

    public ConnectorPresenceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void markSeen(
            UUID accountingSourceId,
            ConnectorPresenceActivity activity,
            int protocolVersion,
            Instant now) {
        if (accountingSourceId == null
                || activity == null
                || protocolVersion < 1
                || protocolVersion > 100
                || now == null) {
            throw new IllegalArgumentException("Invalid connector presence.");
        }

        jdbc.update("""
                INSERT INTO connector_source_presence (
                    accounting_source_id,
                    last_seen_at,
                    last_activity,
                    protocol_version
                ) VALUES (?, ?, ?, ?)
                ON CONFLICT (accounting_source_id) DO UPDATE
                SET last_seen_at = GREATEST(
                            connector_source_presence.last_seen_at,
                            EXCLUDED.last_seen_at),
                    last_activity = CASE
                        WHEN EXCLUDED.last_seen_at >= connector_source_presence.last_seen_at
                            THEN EXCLUDED.last_activity
                        ELSE connector_source_presence.last_activity
                    END,
                    protocol_version = CASE
                        WHEN EXCLUDED.last_seen_at >= connector_source_presence.last_seen_at
                            THEN EXCLUDED.protocol_version
                        ELSE connector_source_presence.protocol_version
                    END
                WHERE connector_source_presence.last_seen_at
                        <= EXCLUDED.last_seen_at - INTERVAL '30 seconds'
                   OR (
                        EXCLUDED.last_seen_at >= connector_source_presence.last_seen_at
                        AND (
                            connector_source_presence.last_activity <> EXCLUDED.last_activity
                            OR connector_source_presence.protocol_version <> EXCLUDED.protocol_version
                        )
                   )
                """,
                accountingSourceId,
                Timestamp.from(now),
                activity.name(),
                protocolVersion);
    }

    public Optional<ConnectorSourcePresence> find(UUID accountingSourceId) {
        if (accountingSourceId == null) {
            return Optional.empty();
        }
        return jdbc.query("""
                SELECT accounting_source_id, last_seen_at, last_activity, protocol_version
                FROM connector_source_presence
                WHERE accounting_source_id = ?
                """,
                (rows, index) -> new ConnectorSourcePresence(
                        rows.getObject("accounting_source_id", UUID.class),
                        rows.getTimestamp("last_seen_at").toInstant(),
                        ConnectorPresenceActivity.valueOf(rows.getString("last_activity")),
                        rows.getInt("protocol_version")),
                accountingSourceId).stream().findFirst();
    }
}
