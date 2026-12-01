package com.finemp.connector.manager;

import java.util.UUID;

record ConnectorManagerAddProfileRequest(
        UUID sourceId,
        UUID templateSourceId,
        String connectorCredential) {

    ConnectorManagerAddProfileRequest {
        if (sourceId == null || templateSourceId == null || sourceId.equals(templateSourceId)) {
            throw new IllegalArgumentException("Source and template source are required and must differ.");
        }
        if (connectorCredential == null || !connectorCredential.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid Connector credential.");
        }
    }

    @Override
    public String toString() {
        return "ConnectorManagerAddProfileRequest[sourceId=" + sourceId
                + ", templateSourceId=" + templateSourceId
                + ", connectorCredential=redacted]";
    }
}
