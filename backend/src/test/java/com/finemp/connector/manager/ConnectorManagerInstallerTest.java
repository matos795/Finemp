package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerInstallerTest {
    @TempDir Path directory;

    @Test
    void secretsAreStagedBeforeElevationAndOnlyEncryptedFilePathCrossesUac() {
        var staging = new CapturingInvoker();
        var elevated = new CapturingInvoker();
        var powershell = Path.of("C:/Windows/System32/WindowsPowerShell/v1.0/powershell.exe");
        var installerScript = Path.of("C:/FINEMP/windows/connector-windows-install.ps1");
        var stagingScript = Path.of("C:/FINEMP/windows/connector-manager-stage-secrets.ps1");
        var installer = ConnectorManagerInstaller.system(
                powershell, installerScript, stagingScript, staging, elevated);
        var request = new ConnectorManagerInstallRequest(
                Path.of("C:/FINEMP/Java21/bin/java.exe"),
                Path.of("C:/FINEMP/finemp-connector.jar"),
                Path.of("C:/FINEMP/connector.properties"));

        var result = installer.install(request);

        assertThat(result.exitCode()).isZero();
        assertThat(staging.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("connector-manager-stage-secrets.ps1")
                    .contains("-ConfigPath")
                    .contains("-OutputPath")
                    .doesNotContain("password=", "token=", "jdbc:firebird");
        });
        assertThat(elevated.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("-Verb RunAs")
                    .contains("connector-windows-install.ps1")
                    .contains("-SealedSecretsPath")
                    .contains("-JavaExePath")
                    .contains("-ConnectorJarPath")
                    .contains("-ConfigPath")
                    .doesNotContain(
                            "Read-Host",
                            "FINEMP_CONNECTOR_",
                            "password=",
                            "Password",
                            "token=",
                            "jdbc:firebird");
        });

        String elevatedCommand = elevated.commands.getFirst().getLast();
        assertThat(elevatedCommand).doesNotContain("'-NonInteractive'");
    }

    @Test
    void failedSecretStagingNeverStartsElevation() {
        var staging = new CapturingInvoker(new ConnectorManagerProcessInvoker.Result(3, "private", "password=private"));
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerInstaller.system(
                Path.of("C:/Windows/powershell.exe"),
                Path.of("C:/FINEMP/windows/connector-windows-install.ps1"),
                Path.of("C:/FINEMP/windows/connector-manager-stage-secrets.ps1"),
                staging,
                elevated);

        var result = installer.install(new ConnectorManagerInstallRequest(
                Path.of("C:/FINEMP/Java21/java.exe"),
                Path.of("C:/FINEMP/connector.jar"),
                Path.of("C:/FINEMP/connector.properties")));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.toString()).doesNotContain("private", "password");
        assertThat(elevated.commands).isEmpty();
    }

    @Test
    void apostrophesInNonSecretPathsAreEscapedAsPowerShellLiterals() {
        var staging = new CapturingInvoker();
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerInstaller.system(
                Path.of("C:/Windows/powershell.exe"),
                Path.of("C:/FINEMP/windows/connector-windows-install.ps1"),
                Path.of("C:/FINEMP/windows/connector-manager-stage-secrets.ps1"),
                staging,
                elevated);

        installer.install(new ConnectorManagerInstallRequest(
                Path.of("C:/O'Brien/Java21/java.exe"),
                Path.of("C:/O'Brien/connector.jar"),
                Path.of("C:/O'Brien/connector.properties")));

        String command = elevated.commands.getFirst().getLast();
        assertThat(command).contains("O''Brien");
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        final Result result;

        CapturingInvoker() {
            this(new Result(0, "", ""));
        }

        CapturingInvoker(Result result) {
            this.result = result;
        }

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return result;
        }
    }
}
