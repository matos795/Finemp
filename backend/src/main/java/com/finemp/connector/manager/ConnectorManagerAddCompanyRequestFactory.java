package com.finemp.connector.manager;

import java.util.Arrays;
import java.util.UUID;

final class ConnectorManagerAddCompanyRequestFactory {

    private ConnectorManagerAddCompanyRequestFactory() {
    }

    static ConnectorManagerAddProfileRequest create(
            String sourceIdText,
            UUID templateSourceId,
            char[] connectorCredential) {
        if (sourceIdText == null || templateSourceId == null || connectorCredential == null) {
            clear(connectorCredential);
            throw new IllegalArgumentException("Add-company fields are required.");
        }

        try {
            UUID sourceId = UUID.fromString(sourceIdText.trim());
            String secret = new String(connectorCredential);
            return new ConnectorManagerAddProfileRequest(
                    sourceId,
                    templateSourceId,
                    secret);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid add-company fields.", invalid);
        } finally {
            clear(connectorCredential);
        }
    }

    private static void clear(char[] value) {
        if (value != null) {
            Arrays.fill(value, '\0');
        }
    }
}
