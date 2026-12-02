package com.finemp.connector.manager;

import java.util.Arrays;
import java.util.UUID;

final class ConnectorManagerUpdateCredentialRequestFactory {

    private ConnectorManagerUpdateCredentialRequestFactory() {
    }

    static ConnectorManagerCredentialUpdateRequest create(
            UUID sourceId,
            char[] connectorCredential) {
        if (sourceId == null || connectorCredential == null) {
            clear(connectorCredential);
            throw new IllegalArgumentException("Credential update fields are required.");
        }

        try {
            return new ConnectorManagerCredentialUpdateRequest(
                    sourceId,
                    new String(connectorCredential));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid credential update fields.", invalid);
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
