package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerConnectionProfileInstallerTest {

    @TempDir Path directory;

    @Test
    void elevationReceivesOnlyPathsAndSourceIdWhileSecretsStayInStagedBundle() throws Exception {
        var stager = new FakeBundleStager(directory);
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerConnectionProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        UUID sourceId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var secrets = Map.of(
                "FINEMP_CONNECTOR_PROFILE_TEST_TOKEN", "A".repeat(43),
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_URL", "jdbc:firebirdsql://localhost/synthetic.fdb",
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_USER", "synthetic-user",
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_PASSWORD", "synthetic-password");
        var result = installer.install(connectionChange(sourceId, secrets));

        assertThat(result.exitCode()).isZero();
        assertThat(stager.secrets).containsExactly(secrets);
        assertThat(elevated.commands).singleElement().satisfies(command -> {
            String joined = String.join(" ", command);
            assertThat(joined)
                    .contains("-CandidateConfigPath", "-StagedSecretPath", "-ProbeSourceId", sourceId.toString(), "-RuntimeRoot")
                    .doesNotContain(
                            "A".repeat(43),
                            "jdbc:firebirdsql://localhost/synthetic.fdb",
                            "synthetic-user",
                            "synthetic-password");
        });
        assertThat(stager.lastPath).doesNotExist();
    }

    @Test
    void failedBundleStagingNeverRequestsElevation() {
        ConnectorManagerSecretBundleStager stager = secrets -> Optional.empty();
        var elevated = new CapturingInvoker();
        var installer = ConnectorManagerConnectionProfileInstaller.system(
                directory.resolve("powershell.exe"),
                directory.resolve("connector-windows-add-profile.ps1"),
                directory.resolve("runtime"),
                stager,
                elevated);

        UUID sourceId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var secrets = Map.of(
                "FINEMP_CONNECTOR_PROFILE_TEST_TOKEN", "A".repeat(43),
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_URL", "jdbc:firebirdsql://localhost/synthetic.fdb",
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_USER", "synthetic-user",
                "FINEMP_CONNECTOR_PROFILE_TEST_JDBC_PASSWORD", "synthetic-password");

        var result = installer.install(connectionChange(sourceId, secrets));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(elevated.commands).isEmpty();
    }

    private static ConnectorManagerProfileEditor.ConnectionProfileChange connectionChange(
            UUID sourceId,
            Map<String, String> secrets) {
        return new ConnectorManagerProfileEditor.ConnectionProfileChange(
                """
                version=1
                profiles=one,p222222222222
                profile.p222222222222.source-id=22222222-2222-2222-2222-222222222222
                profile.p222222222222.credential-env=FINEMP_CONNECTOR_PROFILE_TEST_TOKEN
                profile.p222222222222.jdbc-url-env=FINEMP_CONNECTOR_PROFILE_TEST_JDBC_URL
                profile.p222222222222.jdbc-user-env=FINEMP_CONNECTOR_PROFILE_TEST_JDBC_USER
                profile.p222222222222.jdbc-password-env=FINEMP_CONNECTOR_PROFILE_TEST_JDBC_PASSWORD
                """,
                sourceId,
                secrets);
    }

    private static final class FakeBundleStager implements ConnectorManagerSecretBundleStager {
        final Path directory;
        final java.util.ArrayList<Map<String, String>> secrets = new java.util.ArrayList<>();
        Path lastPath;

        FakeBundleStager(Path directory) {
            this.directory = directory;
        }

        @Override
        public Optional<StagedSecretBundle> stage(Map<String, String> values) {
            secrets.add(Map.copyOf(values));
            try {
                lastPath = Files.writeString(directory.resolve("sealed.clixml"), "<Objs>sealed</Objs>");
                return Optional.of(new StagedSecretBundle(lastPath));
            } catch (Exception failure) {
                return Optional.empty();
            }
        }
    }

    private static final class CapturingInvoker implements ConnectorManagerProcessInvoker {
        final java.util.ArrayList<List<String>> commands = new java.util.ArrayList<>();

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return new Result(0, "", "");
        }
    }
}
