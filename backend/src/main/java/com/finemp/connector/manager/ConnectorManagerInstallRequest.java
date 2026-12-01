package com.finemp.connector.manager;

import java.nio.file.Path;

record ConnectorManagerInstallRequest(Path javaExePath, Path connectorJarPath, Path configPath) {

    ConnectorManagerInstallRequest {
        if (javaExePath == null || connectorJarPath == null || configPath == null) {
            throw new IllegalArgumentException("Installation paths are required.");
        }
        javaExePath = javaExePath.toAbsolutePath().normalize();
        connectorJarPath = connectorJarPath.toAbsolutePath().normalize();
        configPath = configPath.toAbsolutePath().normalize();
    }
}
