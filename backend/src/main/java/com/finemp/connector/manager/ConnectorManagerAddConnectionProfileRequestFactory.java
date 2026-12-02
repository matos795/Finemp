package com.finemp.connector.manager;

import java.util.Arrays;
import java.util.UUID;

final class ConnectorManagerAddConnectionProfileRequestFactory {

    private ConnectorManagerAddConnectionProfileRequestFactory() {
    }

    static ConnectorManagerAddConnectionProfileRequest create(
            String sourceIdText,
            UUID templateSourceId,
            char[] connectorCredential,
            String jdbcUrl,
            String jdbcUser,
            char[] jdbcPassword) {
        if (sourceIdText == null
                || templateSourceId == null
                || connectorCredential == null
                || jdbcUrl == null
                || jdbcUser == null
                || jdbcPassword == null) {
            clear(connectorCredential);
            clear(jdbcPassword);
            throw new IllegalArgumentException("Add-connection fields are required.");
        }

        try {
            UUID sourceId = UUID.fromString(sourceIdText.trim());
            return new ConnectorManagerAddConnectionProfileRequest(
                    sourceId,
                    templateSourceId,
                    new String(connectorCredential),
                    jdbcUrl,
                    jdbcUser,
                    new String(jdbcPassword));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid add-connection fields.", invalid);
        } finally {
            clear(connectorCredential);
            clear(jdbcPassword);
        }
    }

    private static void clear(char[] value) {
        if (value != null) {
            Arrays.fill(value, '\0');
        }
    }
}
