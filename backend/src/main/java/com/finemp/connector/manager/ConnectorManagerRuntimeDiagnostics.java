package com.finemp.connector.manager;

import java.nio.file.Path;

record ConnectorManagerRuntimeDiagnostics(
        boolean available,
        Path javaExePath,
        Path connectorJarPath,
        Path logDirectory,
        String connectorJarSha256) {

    static ConnectorManagerRuntimeDiagnostics unavailable() {
        return new ConnectorManagerRuntimeDiagnostics(false, null, null, null, null);
    }

    @Override
    public String toString() {
        return "ConnectorManagerRuntimeDiagnostics[available=" + available + "]";
    }
}
