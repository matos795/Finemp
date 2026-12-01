package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerProfileInstallerTest {

    @TempDir Path directory;

    @Test
    void elevationReceivesOnlyPathsAndNeverTheCredential() throws Exception {
        var stager = new FakeStager(directory);
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        String reference = "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN";
        var change = new ConnectorManagerProfileEditor.ProfileChange(
                "version=1\nprofiles=one,two\n",
                reference,
                secret);

        var result = installer.install(change);

        assertThat(result.exitCode()).isZero();
        assertThat(stager.references).containsExactly(reference);
        assertThat(stager.secrets).containsExactly(secret);
        assertThat(elevated.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("-Verb RunAs", "-CandidateConfigPath", "-StagedSecretPath", "-RuntimeRoot")
                    .doesNotContain(secret);
        });
        assertThat(stager.lastPath).doesNotExist();
    }

    @Test
    void failedSecretStagingNeverRequestsElevation() {
        ConnectorManagerSecretStager stager = (reference, secret) -> Optional.empty();
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        var result = installer.install(new ConnectorManagerProfileEditor.ProfileChange(
                "version=1\nprofiles=one,two\n",
                "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(elevated.commands).isEmpty();
    }

    @Test
    void unconfirmedRollbackKeepsDedicatedSanitizedExitCode() throws Exception {
        var stager = new FakeStager(directory);
        var elevated = new CapturingInvoker();
        elevated.result = new ConnectorManagerProcessInvoker.Result(
                4,
                "private stdout",
                "token=private");
        var installer = ConnectorManagerProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        var result = installer.install(new ConnectorManagerProfileEditor.ProfileChange(
                "version=1\nprofiles=one,two\n",
                "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.exitCode()).isEqualTo(4);
        assertThat(result.stdout()).isEmpty();
        assertThat(result.stderr()).isEmpty();
        assertThat(result.toString()).doesNotContain("private", "token=");
    }

    @Test
    void elevatedFailureIsCollapsedToASanitizedResult() throws Exception {
        var stager = new FakeStager(directory);
        var elevated = new CapturingInvoker();
        elevated.result = new ConnectorManagerProcessInvoker.Result(
                8,
                "private stdout",
                "token=private");
        var installer = ConnectorManagerProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        var result = installer.install(new ConnectorManagerProfileEditor.ProfileChange(
                "version=1\nprofiles=one,two\n",
                "FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.exitCode()).isEqualTo(3);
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
                lastPath = Files.writeString(
                        directory.resolve("sealed-" + references.size() + ".clixml"),
                        "<Objs>sealed</Objs>");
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
