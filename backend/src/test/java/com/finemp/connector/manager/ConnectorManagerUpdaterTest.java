package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectorManagerUpdaterTest {

    @Test
    void elevatedUpdateCarriesOnlyPathsAndNeverConnectorSecrets() {
        var elevated = new CapturingInvoker();
        var updater = ConnectorManagerUpdater.system(
                Path.of("C:/Windows/System32/WindowsPowerShell/v1.0/powershell.exe"),
                Path.of("C:/FINEMP/windows/connector-windows-update.ps1"),
                Path.of("C:/ProgramData/FINEMP/Connector"),
                elevated);

        var result = updater.update(new ConnectorManagerUpdateRequest(Path.of("C:/FINEMP/new-connector.jar")));

        assertThat(result.exitCode()).isZero();
        assertThat(elevated.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("-Verb RunAs")
                    .contains("connector-windows-update.ps1")
                    .contains("-ConnectorJarPath")
                    .contains("-RuntimeRoot")
                    .doesNotContain(
                            "FINEMP_CONNECTOR_",
                            "password=",
                            "Password",
                            "token=",
                            "jdbc:firebird",
                            "connector.properties",
                            "connector-secrets.clixml");
        });
    }

    @Test
    void mixedDistributionIsRejectedBeforeElevation() {
        var elevated = new CapturingInvoker();
        var updater = ConnectorManagerUpdater.system(
                Path.of("C:/Windows/powershell.exe"),
                Path.of("C:/FINEMP/package/windows/connector-windows-update.ps1"),
                Path.of("C:/ProgramData/FINEMP/Connector"),
                elevated);

        var result = updater.update(new ConnectorManagerUpdateRequest(
                Path.of("C:/FINEMP/other/finemp-connector.jar")));

        assertThat(result.exitCode()).isEqualTo(5);
        assertThat(elevated.commands).isEmpty();
    }

    @Test
    void apostrophesInPathsAreEscapedAsPowerShellLiterals() {
        var elevated = new CapturingInvoker();
        var updater = ConnectorManagerUpdater.system(
                Path.of("C:/Windows/powershell.exe"),
                Path.of("C:/O'Brien/windows/connector-windows-update.ps1"),
                Path.of("C:/ProgramData/FINEMP/Connector"),
                elevated);

        updater.update(new ConnectorManagerUpdateRequest(Path.of("C:/O'Brien/new-connector.jar")));

        assertThat(elevated.commands.getFirst().getLast()).contains("O''Brien");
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
