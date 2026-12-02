package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerSecretBundleStagerTest {

    @TempDir Path directory;

    @Test
    void sendsOnlySecretReferencesOnCommandLineAndValuesThroughProcessEnvironment() throws Exception {
        Path powershell = Files.writeString(directory.resolve("powershell.exe"), "synthetic");
        Path script = Files.writeString(directory.resolve("stage.ps1"), "# synthetic");
        var invoker = new CapturingInvoker();
        var stager = ConnectorManagerSecretBundleStager.system(powershell, script, invoker);
        var secrets = new LinkedHashMap<String, String>();
        secrets.put("FINEMP_CONNECTOR_PROFILE_TEST_TOKEN", "A".repeat(43));
        secrets.put("FINEMP_CONNECTOR_PROFILE_TEST_JDBC_URL", "jdbc:firebirdsql://localhost/synthetic.fdb");
        secrets.put("FINEMP_CONNECTOR_PROFILE_TEST_JDBC_USER", "synthetic-user");
        secrets.put("FINEMP_CONNECTOR_PROFILE_TEST_JDBC_PASSWORD", "synthetic-password");

        var staged = stager.stage(secrets).orElseThrow();

        assertThat(invoker.commands).hasSize(1);
        String command = String.join(" ", invoker.commands.getFirst());
        assertThat(command)
                .contains("-SecretNamesCsv", "FINEMP_CONNECTOR_PROFILE_TEST_TOKEN")
                .doesNotContain(
                        "A".repeat(43),
                        "jdbc:firebirdsql://localhost/synthetic.fdb",
                        "synthetic-user",
                        "synthetic-password");
        assertThat(invoker.environments.getFirst()).containsAllEntriesOf(secrets);

        staged.close();
        assertThat(staged.path()).doesNotExist();
    }

    @Test
    void rejectsInvalidReferencesBeforeStartingAProcess() {
        var invoker = new CapturingInvoker();
        var stager = ConnectorManagerSecretBundleStager.system(
                directory.resolve("powershell.exe"),
                directory.resolve("stage.ps1"),
                invoker);

        assertThat(stager.stage(Map.of(
                "UNSAFE_PASSWORD",
                "synthetic-password"))).isEmpty();
        assertThat(invoker.commands).isEmpty();
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final java.util.ArrayList<List<String>> commands = new java.util.ArrayList<>();
        final java.util.ArrayList<Map<String, String>> environments = new java.util.ArrayList<>();

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            environments.add(Map.of());
            return new Result(0, "", "");
        }

        @Override
        public Result invoke(List<String> command, Map<String, String> environmentOverrides) {
            commands.add(List.copyOf(command));
            environments.add(Map.copyOf(environmentOverrides));
            return new Result(0, "", "");
        }
    }
}
