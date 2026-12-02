package com.finemp.connector.manager;

import java.util.UUID;

record ConnectorManagerAddConnectionProfileRequest(
        UUID sourceId,
        UUID templateSourceId,
        String connectorCredential,
        String jdbcUrl,
        String jdbcUser,
        String jdbcPassword) {

    ConnectorManagerAddConnectionProfileRequest {
        if (sourceId == null || templateSourceId == null || sourceId.equals(templateSourceId)) {
            throw new IllegalArgumentException("Source and template source are required and must differ.");
        }
        if (connectorCredential == null || !connectorCredential.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid Connector credential.");
        }
        jdbcUrl = normalized(jdbcUrl, 2048, "jdbc:firebirdsql:");
        jdbcUser = normalized(jdbcUser, 256, null);
        jdbcPassword = password(jdbcPassword, 4096);
    }

    private static String password(String value, int limit) {
        if (value == null
                || value.isEmpty()
                || value.length() > limit
                || value.chars().anyMatch(character -> character < 32 || character == 127)) {
            throw new IllegalArgumentException("Invalid Firebird connection value.");
        }
        return value;
    }

    private static String normalized(String value, int limit, String prefix) {
        if (value == null) {
            throw new IllegalArgumentException("Invalid Firebird connection value.");
        }
        String normalized = value.trim();
        if (normalized.isEmpty()
                || normalized.length() > limit
                || normalized.chars().anyMatch(character -> character < 32 || character == 127)
                || (prefix != null && !normalized.startsWith(prefix))) {
            throw new IllegalArgumentException("Invalid Firebird connection value.");
        }
        return normalized;
    }

    @Override
    public String toString() {
        return "ConnectorManagerAddConnectionProfileRequest[sourceId=" + sourceId
                + ", templateSourceId=" + templateSourceId
                + ", connectorCredential=redacted, jdbcUrl=redacted, jdbcUser=redacted, jdbcPassword=redacted]";
    }
}
