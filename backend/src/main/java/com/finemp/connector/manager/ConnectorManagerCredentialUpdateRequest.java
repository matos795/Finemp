package com.finemp.connector.manager;

import java.util.Objects;
import java.util.UUID;

record ConnectorManagerCredentialUpdateRequest(
        UUID sourceId,
        String connectorCredential) {

    ConnectorManagerCredentialUpdateRequest {
        Objects.requireNonNull(sourceId);
        if (connectorCredential == null || !connectorCredential.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid Connector credential.");
        }
    }

    @Override
    public String toString() {
        return "ConnectorManagerCredentialUpdateRequest[sourceId=" + sourceId
                + ", connectorCredential=redacted]";
    }
}
