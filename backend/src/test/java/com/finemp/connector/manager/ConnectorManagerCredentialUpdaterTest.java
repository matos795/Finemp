package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerCredentialUpdaterTest {

    @TempDir Path directory;

    @Test
    void elevatedProcessReceivesOnlyNonSecretMetadataAndPaths() throws Exception {
        var stager = new FakeStager(directory);
        var elevated = new CapturingInvoker();
        var updater = ConnectorManagerCredentialUpdater.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-update-profile-secret.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        var target = new ConnectorManagerCredentialTarget(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "FINEMP_CONNECTOR_TOKEN",
                "a".repeat(64));

        var result = updater.update(target, secret);

        assertThat(result.exitCode()).isZero();
        assertThat(stager.references).containsExactly("FINEMP_CONNECTOR_TOKEN");
        assertThat(stager.secrets).containsExactly(secret);
        assertThat(elevated.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains(
                            "-Verb RunAs",
                            "-StagedSecretPath",
                            "-SecretName",
                            "FINEMP_CONNECTOR_TOKEN",
                            "-ExpectedConfigSha256",
                            "a".repeat(64))
                    .doesNotContain(secret);
        });
        assertThat(stager.lastPath).doesNotExist();
    }

    @Test
    void missingStagingNeverElevates() {
        ConnectorManagerSecretStager stager = (reference, secret) -> Optional.empty();
        var elevated = new CapturingInvoker();
        var updater = ConnectorManagerCredentialUpdater.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-update-profile-secret.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        var result = updater.update(
                new ConnectorManagerCredentialTarget(
                        UUID.fromString("11111111-1111-1111-1111-111111111111"),
                        "FINEMP_CONNECTOR_TOKEN",
                        "a".repeat(64)),
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(elevated.commands).isEmpty();
    }

    @Test
    void unconfirmedRollbackKeepsDedicatedSanitizedCode() throws Exception {
        var stager = new FakeStager(directory);
        var elevated = new CapturingInvoker();
        elevated.result = new ConnectorManagerProcessInvoker.Result(
                4,
                "private output",
                "token=private");
        var updater = ConnectorManagerCredentialUpdater.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-update-profile-secret.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        var result = updater.update(
                new ConnectorManagerCredentialTarget(
                        UUID.fromString("11111111-1111-1111-1111-111111111111"),
                        "FINEMP_CONNECTOR_TOKEN",
                        "a".repeat(64)),
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");

        assertThat(result.exitCode()).isEqualTo(4);
        assertThat(result.stdout()).isEmpty();
        assertThat(result.stderr()).isEmpty();
        assertThat(result.toString()).doesNotContain("private", "token=");
    }

    private static final class FakeStager implements ConnectorManagerSecretStager {
        final Path directory;
        final List<String> references = new ArrayList<>();
        final List<String> secrets = new ArrayList<>();
        Path lastPath;

        FakeStager(Path directory) {
            this.directory = directory;
        }

        @Override
        public Optional<StagedSecret> stage(String secretReference, String secret) {
            references.add(secretReference);
            secrets.add(secret);
            try {
                lastPath = Files.writeString(directory.resolve("rotated.clixml"), "<Objs>sealed</Objs>");
                return Optional.of(new StagedSecret(lastPath));
            } catch (Exception failure) {
                return Optional.empty();
            }
        }
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        Result result = new Result(0, "", "");

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return result;
        }
    }
}
