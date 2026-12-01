package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerSecretStagerTest {

    @TempDir Path directory;

    @Test
    void secretTravelsOnlyThroughTheChildEnvironment() throws Exception {
        Path powershell = Files.writeString(directory.resolve("powershell.exe"), "synthetic");
        Path script = Files.writeString(directory.resolve("stage.ps1"), "# synthetic");
        var invoker = new CapturingInvoker();
        var stager = ConnectorManagerSecretStager.system(powershell, script, invoker);
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        String reference = "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN";

        var staged = stager.stage(reference, secret);

        assertThat(staged).isPresent();
        try (var handle = staged.orElseThrow()) {
            assertThat(invoker.commands).singleElement().satisfies(command -> {
                assertThat(command).contains("-SecretName", reference, "-OutputPath");
                assertThat(String.join(" ", command)).doesNotContain(secret);
            });
            assertThat(invoker.environments).singleElement()
                    .isEqualTo(Map.of(reference, secret));
            assertThat(handle.toString()).contains("redacted").doesNotContain(secret);
        }
        assertThat(invoker.outputPath).doesNotExist();
    }

    @Test
    void failedStagingDeletesTheTemporaryFileAndReturnsNoHandle() {
        var invoker = new CapturingInvoker();
        invoker.result = new ConnectorManagerProcessInvoker.Result(3, "private", "token=private");
        var stager = ConnectorManagerSecretStager.system(
                directory.resolve("powershell.exe"),
                directory.resolve("stage.ps1"),
                invoker);

        var staged = stager.stage(
                "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");

        assertThat(staged).isEmpty();
        assertThat(invoker.outputPath).doesNotExist();
    }

    @Test
    void rejectsInvalidReferenceAndCredentialBeforeStartingAProcess() {
        var invoker = new CapturingInvoker();
        var stager = ConnectorManagerSecretStager.system(
                directory.resolve("powershell.exe"),
                directory.resolve("stage.ps1"),
                invoker);

        assertThat(stager.stage("PATH", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")).isEmpty();
        assertThat(stager.stage(
                "FINEMP_CONNECTOR_PROFILE_TOKEN",
                "not-a-connector-secret")).isEmpty();
        assertThat(invoker.commands).isEmpty();
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        final List<Map<String, String>> environments = new ArrayList<>();
        ConnectorManagerProcessInvoker.Result result =
                new ConnectorManagerProcessInvoker.Result(0, "", "");
        Path outputPath;

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return result;
        }

        @Override
        public Result invoke(List<String> command, Map<String, String> environmentOverrides) {
            commands.add(List.copyOf(command));
            environments.add(Map.copyOf(environmentOverrides));
            int outputIndex = command.indexOf("-OutputPath");
            if (outputIndex >= 0 && outputIndex + 1 < command.size()) {
                outputPath = Path.of(command.get(outputIndex + 1));
                if (result.exitCode() == 0) {
                    try {
                        Files.writeString(outputPath, "<Objs>sealed</Objs>");
                    } catch (Exception failure) {
                        return new Result(3, "", "");
                    }
                }
            }
            return result;
        }
    }
}
