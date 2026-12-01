package com.finemp.connector.manager;

import java.nio.file.Path;

record ConnectorManagerUpdateRequest(Path connectorJarPath) {

    ConnectorManagerUpdateRequest {
        if (connectorJarPath == null) {
            throw new IllegalArgumentException("Connector JAR path is required.");
        }
        connectorJarPath = connectorJarPath.toAbsolutePath().normalize();
    }
}
