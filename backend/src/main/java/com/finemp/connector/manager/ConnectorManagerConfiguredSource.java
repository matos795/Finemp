package com.finemp.connector.manager;

import java.util.Objects;
import java.util.UUID;

record ConnectorManagerConfiguredSource(UUID sourceId, String finempHost) {
    ConnectorManagerConfiguredSource {
        Objects.requireNonNull(sourceId);
        if (finempHost == null || finempHost.isBlank() || finempHost.length() > 253) {
            throw new IllegalArgumentException("Invalid configured source.");
        }
        finempHost = finempHost.trim();
    }
}
