package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConnectorManagerDiagnosticsContractTest {

    @Test
    void frameExposesOnlyValidatedLocalDiagnosticsAndConfirmsSafeUninstall() throws Exception {
        String frame = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerFrame.java"));
        String reader = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerRuntimeDiagnosticsReader.java"));
        String service = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerService.java"));
        String logViewer = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerLogViewer.java"));

        assertThat(frame)
                .contains(
                        "SHA-256 do Connector",
                        "Java 21",
                        "Abrir logs",
                        "Último log",
                        "lastDiagnostics.logSummary().displayText()",
                        "Desinstalar runtime",
                        "new ConnectorManagerLogViewer().read(lastDiagnostics.logDirectory())",
                        "Logs do FINEMP Connector",
                        "ConnectorManagerLifecycleAction.UNINSTALL",
                        "runtimeAllowsSourceManagement()")
                .doesNotContain(
                        "Desktop.getDesktop().open",
                        "cmd.exe",
                        "explorer.exe",
                        "Runtime.getRuntime().exec");

        assertThat(service)
                .contains("Runtime desinstalado. Configuração, secrets e logs locais foram preservados.");

        assertThat(logViewer)
                .contains(
                        "LinkOption.NOFOLLOW_LINKS",
                        "MAX_BYTES = 128 * 1024",
                        "name.startsWith(\"connector-\") && name.endsWith(\".log\")",
                        "FileChannel.open(path, StandardOpenOption.READ)")
                .doesNotContain("connector.properties", "connector-secrets.clixml");

        assertThat(reader)
                .contains(
                        "connector-windows-runtime.json",
                        "MessageDigest.getInstance(\"SHA-256\")",
                        "insideRuntimeRoot(jar)",
                        "insideRuntimeRoot(logs)",
                        "path.toRealPath()",
                        "runtimeRoot.toRealPath()",
                        "new ConnectorManagerLogSummaryReader(logs).read()")
                .doesNotContain(
                        "connectorPropertiesPath",
                        "secretsPath");
    }

    @Test
    void preservedSourceConfigurationRemainsViewableButNotMutableWithoutRuntime() throws Exception {
        String frame = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerFrame.java"));

        assertThat(frame)
                .contains(
                        "sourcesDetails.setEnabled(count > 0 && !lifecycleInFlight)",
                        "updateCredential.setEnabled(count > 0 && sourceManagement && !lifecycleInFlight)",
                        "addCompany.setEnabled(count > 0 && count < 8 && sourceManagement && !lifecycleInFlight)")
                .contains(
                        "case RUNNING, STOPPED, FAILED -> true",
                        "case NOT_INSTALLED, INSTALLATION_INCOMPLETE, STATUS_UNAVAILABLE, UNKNOWN -> false");
    }
}
