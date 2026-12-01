package com.finemp.connector.manager;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

final class ConnectorManagerInstallCommand {
    private ConnectorManagerInstallCommand() {}

    static List<String> elevated(
            String powershellExecutable,
            Path installer,
            Path javaExe,
            Path connectorJar,
            Path config,
            Path runtimeRoot) {
        Objects.requireNonNull(powershellExecutable, "powershellExecutable");
        Objects.requireNonNull(installer, "installer");
        Objects.requireNonNull(javaExe, "javaExe");
        Objects.requireNonNull(connectorJar, "connectorJar");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(runtimeRoot, "runtimeRoot");

        // The official installer performs the DPAPI bridge and Start-Process
        // -Verb RunAs itself. Java transports only non-secret paths.
        return List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-File", installer.toString(),
                "-Elevate",
                "-JavaExePath", javaExe.toString(),
                "-ConnectorJarPath", connectorJar.toString(),
                "-ConfigPath", config.toString(),
                "-RuntimeRoot", runtimeRoot.toString());
    }
}
