package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerProfileInstallerTest {

    @TempDir
    Path directory;

    @Test
    void stagesSecretThroughEnvironmentAndNeverAddsItToCommandLine() throws Exception {
        Path powershell = Files.writeString(directory.resolve("powershell.exe"), "synthetic");
        Path stager = Files.writeString(directory.resolve("stage.ps1"), "# synthetic");
        Path installer = Files.writeString(directory.resolve("add.ps1"), "# synthetic");
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Path config = Files.writeString(directory.resolve("connector.properties"), "profiles=one");

        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        var change = new ConnectorManagerProfileEditor.ProfileChange(
                "profiles=one,two\n",
                "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                secret);

        var staging = new RecordingInvoker();
        var elevated = new RecordingInvoker();
        var profileInstaller = ConnectorManagerProfileInstaller.system(
                powershell, stager, installer, runtime, staging, elevated);

        var result = profileInstaller.install(config, change);

        assertThat(result.exitCode()).isZero();
        assertThat(staging.commands).hasSize(1);
        assertThat(staging.environments).singleElement()
                .containsEntry(change.tokenReference(), secret);
        assertThat(String.join(" ", staging.commands.getFirst())).doesNotContain(secret);
        assertThat(String.join(" ", elevated.commands.getFirst())).doesNotContain(secret);
        assertThat(elevated.environments.getFirst()).isEmpty();
    }

    @Test
    void stagingFailureStopsBeforeElevation() throws Exception {
        Path powershell = Files.writeString(directory.resolve("powershell.exe"), "synthetic");
        Path stager = Files.writeString(directory.resolve("stage.ps1"), "# synthetic");
        Path installer = Files.writeString(directory.resolve("add.ps1"), "# synthetic");
        Path runtime = Files.createDirectories(directory.resolve("runtime"));
        Path config = Files.writeString(directory.resolve("connector.properties"), "profiles=one");

        var staging = new RecordingInvoker();
        staging.next = new ConnectorManagerProcessInvoker.Result(3, "private", "token=private");
        var elevated = new RecordingInvoker();
        var profileInstaller = ConnectorManagerProfileInstaller.system(
                powershell, stager, installer, runtime, staging, elevated);

        var result = profileInstaller.install(
                config,
                new ConnectorManagerProfileEditor.ProfileChange(
                        "profiles=one,two\n",
                        "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(elevated.commands).isEmpty();
        assertThat(result.toString()).doesNotContain("private", "token=");
    }

    private static final class RecordingInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        final List<Map<String, String>> environments = new ArrayList<>();
        Result next = new Result(0, "", "");

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            environments.add(Map.of());
            return next;
        }

        @Override
        public Result invoke(List<String> command, Map<String, String> environment) {
            commands.add(List.copyOf(command));
            environments.add(Map.copyOf(environment));
            return next;
        }
    }
}
