package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectorManagerInstallerTest {

    @Test
    void elevatedInstallerCallsOnlyTheOfficialWindowsInstallerWithoutSecretsInArguments() {
        var invoker = new CapturingInvoker();
        var powershell = Path.of("C:/Windows/System32/WindowsPowerShell/v1.0/powershell.exe");
        var installerScript = Path.of("C:/FINEMP/windows/connector-windows-install.ps1");
        var installer = ConnectorManagerInstaller.system(powershell, installerScript, invoker);
        var request = new ConnectorManagerInstallRequest(
                Path.of("C:/FINEMP/Java21/bin/java.exe"),
                Path.of("C:/FINEMP/finemp-connector.jar"),
                Path.of("C:/FINEMP/connector.properties"));

        var result = installer.install(request);

        assertThat(result.exitCode()).isZero();
        assertThat(invoker.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("-Verb RunAs")
                    .contains("connector-windows-install.ps1")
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
        String elevatedCommand = invoker.commands.getFirst().getLast();
        assertThat(elevatedCommand).doesNotContain("' -NonInteractive '", "'-NonInteractive'");
    }

    @Test
    void apostrophesInNonSecretPathsAreEscapedAsPowerShellLiterals() {
        var invoker = new CapturingInvoker();
        var installer = ConnectorManagerInstaller.system(
                Path.of("C:/Windows/powershell.exe"),
                Path.of("C:/FINEMP/windows/connector-windows-install.ps1"),
                invoker);

        installer.install(new ConnectorManagerInstallRequest(
                Path.of("C:/O'Brien/Java21/java.exe"),
                Path.of("C:/O'Brien/connector.jar"),
                Path.of("C:/O'Brien/connector.properties")));

        String command = invoker.commands.getFirst().getLast();
        assertThat(command).contains("O''Brien");
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return new Result(0, "", "");
        }
    }
}
