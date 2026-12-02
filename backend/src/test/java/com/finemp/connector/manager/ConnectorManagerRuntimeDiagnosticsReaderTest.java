package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerRuntimeDiagnosticsReaderTest {

    @TempDir Path directory;

    @Test
    void readsOnlyExpectedLocalRuntimeMetadataAndCalculatesInstalledJarHash() throws Exception {
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Path java = Files.writeString(directory.resolve("java.exe"), "synthetic-java");
        Path jar = Files.writeString(runtime.resolve("finemp-connector.jar"), "synthetic-connector");
        Path logs = Files.createDirectories(runtime.resolve("logs"));
        Files.writeString(
                logs.resolve("connector-20261202.log"),
                "[2026-12-02T10:00:00] runtime-exit code=3\nprivate=ignored\n");
        Files.writeString(runtime.resolve("connector-windows-runtime.json"), """
                {
                  "version": 1,
                  "javaExePath": "%s",
                  "connectorJarPath": "%s",
                  "connectorPropertiesPath": "%s",
                  "secretsPath": "%s",
                  "logDirectory": "%s"
                }
                """.formatted(
                        json(java),
                        json(jar),
                        json(runtime.resolve("connector.properties")),
                        json(runtime.resolve("connector-secrets.clixml")),
                        json(logs)));

        var diagnostics = new ConnectorManagerRuntimeDiagnosticsReader(runtime).read();

        assertThat(diagnostics.available()).isTrue();
        assertThat(diagnostics.javaExePath()).isEqualTo(java.toAbsolutePath().normalize());
        assertThat(diagnostics.connectorJarPath()).isEqualTo(jar.toAbsolutePath().normalize());
        assertThat(diagnostics.logDirectory()).isEqualTo(logs.toAbsolutePath().normalize());
        assertThat(diagnostics.connectorJarSha256()).isEqualTo(sha256(jar));
        assertThat(diagnostics.logSummary()).satisfies(summary -> {
            assertThat(summary.available()).isTrue();
            assertThat(summary.state()).isEqualTo(ConnectorManagerLogSummary.State.EXITED);
            assertThat(summary.exitCode()).isEqualTo(3);
        });
        assertThat(diagnostics.toString())
                .doesNotContain(java.toString(), jar.toString(), logs.toString());
    }

    @Test
    void refusesLogDirectoryOrJarOutsideProtectedRuntimeRoot() throws Exception {
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Path java = Files.writeString(directory.resolve("java.exe"), "synthetic-java");
        Path externalJar = Files.writeString(directory.resolve("external.jar"), "synthetic");
        Path externalLogs = Files.createDirectories(directory.resolve("external-logs"));

        Files.writeString(runtime.resolve("connector-windows-runtime.json"), """
                {
                  "version": 1,
                  "javaExePath": "%s",
                  "connectorJarPath": "%s",
                  "logDirectory": "%s"
                }
                """.formatted(json(java), json(externalJar), json(externalLogs)));

        assertThat(new ConnectorManagerRuntimeDiagnosticsReader(runtime).read().available()).isFalse();
    }

    @Test
    void refusesLogDirectorySymlinkThatEscapesTheProtectedRuntimeRoot() throws Exception {
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Path java = Files.writeString(directory.resolve("java.exe"), "synthetic-java");
        Path jar = Files.writeString(runtime.resolve("finemp-connector.jar"), "synthetic-connector");
        Path externalLogs = Files.createDirectories(directory.resolve("external-logs"));
        Path logs = runtime.resolve("logs");
        try {
            Files.createSymbolicLink(logs, externalLogs);
        } catch (Exception unsupported) {
            Assumptions.assumeTrue(false, "Symbolic links are unavailable in this test environment.");
            return;
        }

        Files.writeString(runtime.resolve("connector-windows-runtime.json"), """
                {
                  "version": 1,
                  "javaExePath": "%s",
                  "connectorJarPath": "%s",
                  "logDirectory": "%s"
                }
                """.formatted(json(java), json(jar), json(logs)));

        assertThat(new ConnectorManagerRuntimeDiagnosticsReader(runtime).read().available()).isFalse();
    }

    @Test
    void malformedOrUnsupportedRuntimeMetadataIsUnavailableWithoutEchoingContent() throws Exception {
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Files.writeString(
                runtime.resolve("connector-windows-runtime.json"),
                "{\"version\":99,\"privateToken\":\"synthetic-private\"}");

        var diagnostics = new ConnectorManagerRuntimeDiagnosticsReader(runtime).read();

        assertThat(diagnostics.available()).isFalse();
        assertThat(diagnostics.toString()).doesNotContain("synthetic-private");
    }

    private static String json(Path path) {
        return path.toAbsolutePath().normalize().toString().replace("\\", "\\\\");
    }

    private static String sha256(Path path) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
    }
}
