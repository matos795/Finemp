package com.finemp.connector.manager;

import java.nio.file.Path;

/**
 * Non-secret operator selections for one local installation attempt.
 * Secrets remain outside this object and are consumed by the official PowerShell installer.
 */
record ConnectorManagerInstallRequest(
        Path javaExePath,
        Path connectorJarPath,
        Path configPath) {
}
