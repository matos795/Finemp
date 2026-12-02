-- V67 follows #383/V66 billing occurrences; this table stores only source-scoped operational presence.
CREATE TABLE connector_source_presence (
    accounting_source_id UUID PRIMARY KEY REFERENCES accounting_sources(id) ON DELETE CASCADE,
    last_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_activity VARCHAR(20) NOT NULL CHECK (last_activity IN ('POLL', 'SYNC')),
    protocol_version INTEGER NOT NULL CHECK (protocol_version >= 1 AND protocol_version <= 100)
);
