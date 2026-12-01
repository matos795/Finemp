package com.finemp.connector.manager;

import java.util.Objects;
import java.util.UUID;

record ConnectorManagerCredentialTarget(
        UUID sourceId,
        String credentialReference,
        String configSha256) {

    ConnectorManagerCredentialTarget {
        Objects.requireNonNull(sourceId);
        if (credentialReference == null
                || !credentialReference.matches("FINEMP_CONNECTOR_[A-Z0-9_]{1,100}")
                || configSha256 == null
                || !configSha256.matches("[a-f0-9]{64}")) {
            throw new IllegalArgumentException("Invalid Connector credential target.");
        }
    }

    @Override
    public String toString() {
        return "ConnectorManagerCredentialTarget[sourceId=" + sourceId + ", reference=redacted]";
    }
}
