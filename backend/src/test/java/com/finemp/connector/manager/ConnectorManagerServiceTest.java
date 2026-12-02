package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerServiceTest {
    @TempDir Path directory;

    @Test
    void missingRuntimeIsReportedAsNotInstalledWithoutStartingAnyProcess() {
        var invoker = new FakeInvoker();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var status = service.status();

        assertThat(status.state()).isEqualTo(ConnectorManagerStatus.State.NOT_INSTALLED);
        assertThat(status.lastRunTime()).isNull();
        assertThat(status.lastTaskResult()).isNull();
        assertThat(invoker.commands).isEmpty();
    }

    @Test
    void statusParsesOnlyKnownFieldsAndNeverEchoesUnexpectedOutput() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                """
                TaskName : FINEMP Connector
                State : Running
                LastRunTime : 26/11/2026 14:20:00
                LastTaskResult : 0
                PRIVATE_TOKEN : should-never-appear
                """,
                "synthetic private stderr");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var status = service.status();

        assertThat(status.state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(status.lastRunTime()).isEqualTo("26/11/2026 14:20:00");
        assertThat(status.lastTaskResult()).isZero();
        assertThat(status.toString()).doesNotContain("should-never-appear", "synthetic private stderr", "PRIVATE_TOKEN");
        assertThat(invoker.commands).singleElement().satisfies(command -> {
            assertThat(command).contains("-Action", "Status");
            assertThat(command).doesNotContain("Stop", "Restart", "Uninstall");
        });
    }

    @Test
    void installedRuntimeWithUnavailableStatusCommandIsNotReportedAsNotInstalled() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                1,
                "",
                "Access is denied");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var status = service.status();

        assertThat(status.state()).isEqualTo(ConnectorManagerStatus.State.STATUS_UNAVAILABLE);
        assertThat(status.lastRunTime()).isNull();
        assertThat(status.lastTaskResult()).isNull();
        assertThat(status.toString()).doesNotContain("Access is denied");
        assertThat(invoker.commands).hasSize(1);
    }

    @Test
    void preservedRuntimeFilesWithMissingTaskAreReportedAsNotInstalled() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                "State : NotInstalled\n",
                "");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var status = service.status();

        assertThat(status.state()).isEqualTo(ConnectorManagerStatus.State.NOT_INSTALLED);
        assertThat(status.lastRunTime()).isNull();
        assertThat(status.lastTaskResult()).isNull();
    }

    @Test
    void uninstallDelegatesToWindowsControlAndPreservesLocalRuntimeFiles() throws Exception {
        installedRuntime();
        Files.writeString(directory.resolve("connector.properties"), "synthetic-config");
        Files.writeString(directory.resolve("connector-secrets.clixml"), "synthetic-sealed");
        Files.createDirectories(directory.resolve("logs"));

        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", ""));
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var result = service.changeRuntimeState(ConnectorManagerLifecycleAction.UNINSTALL);

        assertThat(result.success()).isTrue();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.NOT_INSTALLED);
        assertThat(result.message()).contains("preservados");
        assertThat(invoker.commands).hasSize(1);
        assertThat(invoker.commands.get(0)).contains("-Action", "Uninstall");
        assertThat(directory.resolve("connector.properties")).exists();
        assertThat(directory.resolve("connector-secrets.clixml")).exists();
        assertThat(directory.resolve("logs")).isDirectory();
    }

    @Test
    void nonZeroLastTaskResultIsReportedAsFailedWhenTaskIsNotRunning() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastRunTime : 26/11/2026 14:20:00\nLastTaskResult : 3\n",
                "");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        assertThat(service.status().state()).isEqualTo(ConnectorManagerStatus.State.FAILED);
    }

    @Test
    void unsignedWindowsTaskResultIsPreservedAndClassifiedAsFailed() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastRunTime : 26/11/2026 14:20:00\nLastTaskResult : 2147942402\n",
                "");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var status = service.status();

        assertThat(status.state()).isEqualTo(ConnectorManagerStatus.State.FAILED);
        assertThat(status.lastTaskResult()).isEqualTo(2147942402L);
    }

    @Test
    void installRejectsMissingFilesBeforeAnyProcessOrElevation() {
        var invoker = new FakeInvoker();
        var installer = new FakeInstaller();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        var result = service.installRuntime(new ConnectorManagerInstallRequest(
                directory.resolve("java.exe"),
                directory.resolve("connector.jar"),
                directory.resolve("connector.properties")));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("arquivos locais válidos");
        assertThat(invoker.commands).isEmpty();
        assertThat(installer.requests).isEmpty();
    }

    @Test
    void installRequiresJava21BeforeValidatingTheConnector() throws Exception {
        var request = installationFiles();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", "openjdk version \"17.0.13\""));
        var installer = new FakeInstaller();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        var result = service.installRuntime(request);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Java 21");
        assertThat(invoker.commands).singleElement().satisfies(command ->
                assertThat(command).contains(request.javaExePath().toString(), "-version"));
        assertThat(installer.requests).isEmpty();
    }

    @Test
    void installRequiresConnectorValidationBeforeElevationAndNeverEchoesProcessOutput() throws Exception {
        var request = installationFiles();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", "openjdk version \"21.0.13\""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(4, "private stdout", "password=private"));
        var installer = new FakeInstaller();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        var result = service.installRuntime(request);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("recusou a configuração");
        assertThat(result.toString()).doesNotContain("private", "password");
        assertThat(invoker.commands).hasSize(2);
        assertThat(invoker.commands.get(1)).contains(
                request.javaExePath().toString(),
                "-jar",
                request.connectorJarPath().toString(),
                "--validate",
                request.configPath().toString());
        assertThat(installer.requests).isEmpty();
    }

    @Test
    void installDelegatesOnlyAfterValidationAndRefreshesTheRealRuntimeStatus() throws Exception {
        var request = installationFiles();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", "openjdk version \"21.0.13\""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "valid", ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastRunTime : 01/12/2026 01:30:00\nLastTaskResult : 0\n",
                ""));
        var installer = new FakeInstaller();
        installer.onInstall = this::installedRuntime;
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        var result = service.installRuntime(request);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Runtime instalado e em execução.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(installer.requests).containsExactly(request);
        assertThat(invoker.commands).hasSize(3);
        assertThat(String.join(" ", invoker.commands.get(0))).doesNotContain("password", "token=", "FINEMP_CONNECTOR_");
        assertThat(String.join(" ", invoker.commands.get(1))).doesNotContain("password", "token=", "FINEMP_CONNECTOR_");
    }

    @Test
    void installedRuntimeNeverOffersDestructiveReinstallation() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                "");
        var installer = new FakeInstaller();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        var result = service.installRuntime(new ConnectorManagerInstallRequest(
                directory.resolve("java.exe"),
                directory.resolve("connector.jar"),
                directory.resolve("connector.properties")));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("já está instalado");
        assertThat(installer.requests).isEmpty();
    }

    @Test
    void partialRuntimeWithoutCompletedTaskIsRetryable() throws Exception {
        partialRuntime();
        var request = installationFiles();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", "openjdk version \"21.0.13\""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "valid", ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var installer = new FakeInstaller();
        installer.onInstall = this::installedRuntime;
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker, installer);

        assertThat(service.status().state()).isEqualTo(ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE);

        var result = service.installRuntime(request);

        assertThat(result.success()).isTrue();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(installer.requests).containsExactly(request);
    }

    @Test
    void pendingMarkerWinsEvenIfAPartialTaskWouldBeVisible() throws Exception {
        partialRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                "");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        assertThat(service.status().state()).isEqualTo(ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE);
        assertThat(invoker.commands).isEmpty();
    }

    @Test
    void legacyRuntimeWithoutMarkersRemainsInstalledWhenStatusIsUnavailable() throws Exception {
        legacyRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(1, "", "Access is denied");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        assertThat(service.status().state()).isEqualTo(ConnectorManagerStatus.State.STATUS_UNAVAILABLE);
    }

    @Test
    void completedRuntimeWithUnavailableStatusIsNotMistakenForIncompleteInstall() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(1, "", "Access is denied");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        assertThat(service.status().state()).isEqualTo(ConnectorManagerStatus.State.STATUS_UNAVAILABLE);
    }

    @Test
    void validationDelegatesToInstalledRunnerWithoutSecretValuesInArguments() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(0, "Configuração local válida.", "");
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var result = service.validateInstalledConfiguration();

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Configuração local válida.");
        assertThat(invoker.commands).singleElement().satisfies(command -> {
            assertThat(command).contains("-ValidateOnly");
            assertThat(command).contains(directory.resolve("connector-windows-run.ps1").toString());
            assertThat(String.join(" ", command)).doesNotContain(
                    "FINEMP_CONNECTOR_", "password", "token=", "jdbc:firebird", "private");
        });
    }

    @Test
    void lifecycleDelegatesOnlyToTheExistingControlScriptAndRefreshesObservedStatus() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "private action output", ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastRunTime : 26/11/2026 14:30:00\nLastTaskResult : 0\n",
                ""));
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var result = service.changeRuntimeState(ConnectorManagerLifecycleAction.START);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Comando enviado ao Connector.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(invoker.commands).hasSize(2);
        assertThat(invoker.commands.get(0))
                .contains(directory.resolve("connector-windows-control.ps1").toString(), "-Action", "Start")
                .doesNotContain("Uninstall", "Stop", "Restart");
        assertThat(invoker.commands.get(1)).contains("-Action", "Status");
        assertThat(result.toString()).doesNotContain("private action output");
    }

    @Test
    void stopAndRestartUseTheSameLifecycleAuthorityWithoutSecretsInArguments() throws Exception {
        installedRuntime();
        for (var action : List.of(ConnectorManagerLifecycleAction.STOP, ConnectorManagerLifecycleAction.RESTART)) {
            var invoker = new FakeInvoker();
            invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", ""));
            invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                    0,
                    "State : Ready\nLastTaskResult : 0\n",
                    ""));
            var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

            service.changeRuntimeState(action);

            String command = String.join(" ", invoker.commands.get(0));
            assertThat(command).contains("-Action", action.scriptValue());
            assertThat(command).doesNotContain(
                    "FINEMP_CONNECTOR_", "password", "token=", "jdbc:firebird", "private");
        }
    }

    @Test
    void lifecycleFailureIsSanitizedAndStillRefreshesStatus() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                7,
                "private stdout",
                "password=private-value"));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 7\n",
                ""));
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var result = service.changeRuntimeState(ConnectorManagerLifecycleAction.RESTART);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isEqualTo("Não foi possível alterar o estado do Connector.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.FAILED);
        assertThat(result.toString()).doesNotContain("private", "password");
        assertThat(invoker.commands).hasSize(2);
    }

    @Test
    void missingRuntimeRejectsLifecycleWithoutStartingAProcess() {
        var invoker = new FakeInvoker();
        var service = new ConnectorManagerService(directory, "powershell.exe", invoker);

        var result = service.changeRuntimeState(ConnectorManagerLifecycleAction.START);

        assertThat(result.success()).isFalse();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.NOT_INSTALLED);
        assertThat(invoker.commands).isEmpty();
    }

    @Test
    void failedValidationReturnsAConstantActionableMessageInsteadOfProcessOutput() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.next = new ConnectorManagerProcessInvoker.Result(
                3,
                "private stdout",
                "password=private-value");

        var result = new ConnectorManagerService(directory, "powershell.exe", invoker)
                .validateInstalledConfiguration();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isEqualTo(
                "Não foi possível validar a configuração instalada do Connector.");
        assertThat(result.toString()).doesNotContain("private", "password");
    }

    @Test
    void configuredSourcesUseTheRuntimeParserAndExposeOnlySourceAndFinempHost() throws Exception {
        installedRuntime();
        Files.writeString(directory.resolve("connector.properties"), """
                version=1
                profiles=one,two
                profile.one.source-id=11111111-1111-1111-1111-111111111111
                profile.one.origin=https://app.finemp.com.br
                profile.one.credential-env=FINEMP_CONNECTOR_TOKEN_ONE
                profile.one.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.one.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.one.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.one.identity-table=ESTAB
                profile.one.identity-code-column=CODIGOEMPRESA
                profile.one.identity-cnpj-column=CNPJ
                profile.two.source-id=22222222-2222-2222-2222-222222222222
                profile.two.origin=https://app.finemp.com.br
                profile.two.credential-env=FINEMP_CONNECTOR_TOKEN_TWO
                profile.two.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.two.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.two.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.two.identity-table=ESTAB
                profile.two.identity-code-column=CODIGOEMPRESA
                profile.two.identity-cnpj-column=CNPJ
                """);
        var service = new ConnectorManagerService(directory, "powershell.exe", new FakeInvoker());

        var result = service.configuredSources();

        assertThat(result.available()).isTrue();
        assertThat(result.message()).isEqualTo("2 fontes configuradas.");
        assertThat(result.sources()).extracting(ConnectorManagerConfiguredSource::sourceId)
                .containsExactly(
                        java.util.UUID.fromString("11111111-1111-1111-1111-111111111111"),
                        java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"));
        assertThat(result.sources()).extracting(ConnectorManagerConfiguredSource::finempHost)
                .containsOnly("app.finemp.com.br");
        assertThat(result.toString()).doesNotContain(
                "FINEMP_CONNECTOR_TOKEN",
                "FINEMP_CONNECTOR_JDBC",
                "password",
                "jdbc:");
    }

    @Test
    void configuredSourcesFailClosedWithoutEchoingInvalidConfiguration() throws Exception {
        installedRuntime();
        Files.writeString(
                directory.resolve("connector.properties"),
                "version=1\nprofiles=broken\nprivate=FINEMP_CONNECTOR_PRIVATE_TOKEN\n");
        var service = new ConnectorManagerService(directory, "powershell.exe", new FakeInvoker());

        var result = service.configuredSources();

        assertThat(result.available()).isFalse();
        assertThat(result.sources()).isEmpty();
        assertThat(result.message()).isEqualTo("Não foi possível ler as fontes configuradas.");
        assertThat(result.toString()).doesNotContain("PRIVATE_TOKEN", "private=");
    }

    @Test
    void addProfileAppliesPreparedConfigAndPreservesRunningState() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = java.util.UUID.fromString("22222222-2222-2222-2222-222222222222");
        writeInstalledProfile(templateSource);

        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var profileInstaller = new FakeProfileInstaller();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                profileInstaller);
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

        var result = service.addProfile(new ConnectorManagerAddProfileRequest(
                newSource,
                templateSource,
                secret));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Empresa adicionada ao Connector e runtime em execução.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(profileInstaller.changes).singleElement().satisfies(change -> {
            assertThat(change.propertiesContent())
                    .contains("profile.p222222222222.source-id=" + newSource)
                    .doesNotContain(secret);
            assertThat(change.connectorCredential()).isEqualTo(secret);
            assertThat(change.toString()).doesNotContain(secret);
        });
        assertThat(result.toString()).doesNotContain(secret);
    }

    @Test
    void addProfileRejectsDuplicateSourceBeforeSecretPersistence() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var profileInstaller = new FakeProfileInstaller();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                profileInstaller);

        var result = service.addProfile(new ConnectorManagerAddProfileRequest(
                source,
                java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Não foi possível preparar");
        assertThat(profileInstaller.changes).isEmpty();
    }

    @Test
    void addProfileDoesNotClaimStoppedStateWhenPostApplyStatusIsUnknown() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(templateSource);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : SomethingUnexpected\nLastTaskResult : 0\n",
                ""));
        var profileInstaller = new FakeProfileInstaller();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                profileInstaller);

        var result = service.addProfile(new ConnectorManagerAddProfileRequest(
                java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                templateSource,
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("não foi possível confirmar o estado parado");
        assertThat(profileInstaller.changes).hasSize(1);
    }

    @Test
    void addProfileWarnsWhenAutomaticRollbackCannotBeConfirmed() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(templateSource);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                ""));
        var profileInstaller = new FakeProfileInstaller();
        profileInstaller.result = new ConnectorManagerProcessInvoker.Result(4, "", "");
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                profileInstaller);

        var result = service.addProfile(new ConnectorManagerAddProfileRequest(
                java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                templateSource,
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(result.success()).isFalse();
        assertThat(result.message())
                .contains("restauração automática não pôde ser confirmada")
                .contains("Não sincronize");
    }

    @Test
    void addProfileFailureReturnsSanitizedRollbackMessage() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(templateSource);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var profileInstaller = new FakeProfileInstaller();
        profileInstaller.result = new ConnectorManagerProcessInvoker.Result(
                3,
                "private output",
                "token=private");
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                profileInstaller);
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

        var result = service.addProfile(new ConnectorManagerAddProfileRequest(
                java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                templateSource,
                secret));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("preservada ou restaurada");
        assertThat(result.toString()).doesNotContain(secret, "private", "token=");
    }

    @Test
    void addDedicatedConnectionProfilePreservesRunningStateAndNeverReturnsSecrets() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = java.util.UUID.fromString("22222222-2222-2222-2222-222222222222");
        writeInstalledProfile(templateSource);

        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));

        var connectionInstaller = new FakeConnectionProfileInstaller();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                connectionInstaller,
                new ConnectorManagerCredentialTargetResolver(),
                ConnectorManagerCredentialUpdater.unavailable());

        String token = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        String jdbcUrl = "jdbc:firebirdsql://localhost:3050/synthetic.fdb";
        String jdbcUser = "synthetic-user";
        String jdbcPassword = "synthetic-password";

        var result = service.addConnectionProfile(
                new ConnectorManagerAddConnectionProfileRequest(
                        newSource,
                        templateSource,
                        token,
                        jdbcUrl,
                        jdbcUser,
                        jdbcPassword));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo(
                "Empresa adicionada com nova conexão Firebird e runtime em execução.");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(connectionInstaller.changes).singleElement().satisfies(change -> {
            assertThat(change.sourceId()).isEqualTo(newSource);
            assertThat(change.secrets().values()).contains(
                    token,
                    jdbcUrl,
                    jdbcUser,
                    jdbcPassword);
            assertThat(change.propertiesContent()).doesNotContain(
                    token,
                    jdbcUrl,
                    jdbcUser,
                    jdbcPassword);
            assertThat(change.toString()).doesNotContain(
                    token,
                    jdbcUrl,
                    jdbcUser,
                    jdbcPassword);
        });
        assertThat(result.toString()).doesNotContain(
                token,
                jdbcUrl,
                jdbcUser,
                jdbcPassword);
    }

    @Test
    void dedicatedConnectionFailureReportsRollbackWithoutEchoingPrivateDiagnostics() throws Exception {
        installedRuntime();
        var templateSource = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(templateSource);

        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));

        var connectionInstaller = new FakeConnectionProfileInstaller();
        connectionInstaller.result = new ConnectorManagerProcessInvoker.Result(
                3,
                "private JDBC output",
                "password=synthetic-private");

        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                connectionInstaller,
                new ConnectorManagerCredentialTargetResolver(),
                ConnectorManagerCredentialUpdater.unavailable());

        var result = service.addConnectionProfile(
                new ConnectorManagerAddConnectionProfileRequest(
                        java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                        "jdbc:firebirdsql://localhost:3050/synthetic.fdb",
                        "synthetic-user",
                        "synthetic-password"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("preservada ou restaurada");
        assertThat(result.toString()).doesNotContain(
                "private JDBC output",
                "password=synthetic-private",
                "synthetic-password");
    }

    @Test
    void updateRuntimeExplainsWhenJarComesFromAnotherDistribution() throws Exception {
        installedRuntime();
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var updater = new ConnectorManagerUpdater() {
            @Override
            public ConnectorManagerProcessInvoker.Result update(ConnectorManagerUpdateRequest request) {
                return new ConnectorManagerProcessInvoker.Result(5, "", "");
            }
        };
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                updater);

        Path jar = Files.writeString(directory.resolve("new-connector.jar"), "synthetic");
        var result = service.updateRuntime(new ConnectorManagerUpdateRequest(jar));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("mesmo pacote deste Connector Manager");
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
    }

    @Test
    void updateCredentialUsesOnlyTheConfiguredSourceSecretAndKeepsRuntimeRunning() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var credentialUpdater = new FakeCredentialUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);
        String secret = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(source, secret));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("Credencial atualizada e Connector em execução.");
        assertThat(credentialUpdater.targets).singleElement().satisfies(target -> {
            assertThat(target.sourceId()).isEqualTo(source);
            assertThat(target.credentialReference()).isEqualTo("FINEMP_CONNECTOR_TOKEN");
            assertThat(target.configSha256()).matches("[a-f0-9]{64}");
            assertThat(target.toString()).doesNotContain("FINEMP_CONNECTOR_TOKEN", target.configSha256());
        });
        assertThat(credentialUpdater.secrets).containsExactly(secret);
        assertThat(result.toString()).doesNotContain(secret);
    }

    @Test
    void updateCredentialRecoversFailedRuntimeAfterApplyingTheNewSecret() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 3\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 3\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 3\n",
                ""));

        var credentialUpdater = new FakeCredentialUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);
        String secret = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(source, secret));

        assertThat(result.success()).isTrue();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.RUNNING);
        assertThat(result.message()).isEqualTo(
                "Credencial atualizada e Connector recuperado em execução.");
        assertThat(invoker.commands).hasSize(4);
        assertThat(invoker.commands.get(2)).contains("-Action", "Start");
        assertThat(result.toString()).doesNotContain(secret);
    }

    @Test
    void updateCredentialReportsWhenFailedRuntimeCannotBeRecovered() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 3\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 3\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(0, "", ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 3\n",
                ""));

        var credentialUpdater = new FakeCredentialUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(
                        source,
                        "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"));

        assertThat(result.success()).isFalse();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.FAILED);
        assertThat(result.message())
                .contains("credencial foi atualizada")
                .contains("não voltou a executar");
        assertThat(invoker.commands.get(2)).contains("-Action", "Start");
    }

    @Test
    void updateCredentialPreservesIntentionalStoppedRuntime() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                ""));

        var credentialUpdater = new FakeCredentialUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(
                        source,
                        "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"));

        assertThat(result.success()).isTrue();
        assertThat(result.status().state()).isEqualTo(ConnectorManagerStatus.State.STOPPED);
        assertThat(result.message()).isEqualTo(
                "Credencial atualizada. O estado parado foi preservado.");
        assertThat(invoker.commands).hasSize(2);
    }

    @Test
    void updateCredentialRejectsSourceThatIsNotConfiguredBeforeStaging() throws Exception {
        installedRuntime();
        writeInstalledProfile(java.util.UUID.fromString("11111111-1111-1111-1111-111111111111"));
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        var credentialUpdater = new FakeCredentialUpdater();
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(
                        java.util.UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("não está configurada");
        assertThat(credentialUpdater.targets).isEmpty();
    }

    @Test
    void updateCredentialWarnsWhenSecretVaultRollbackCannotBeConfirmed() throws Exception {
        installedRuntime();
        var source = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        writeInstalledProfile(source);
        var invoker = new FakeInvoker();
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Running\nLastTaskResult : 0\n",
                ""));
        invoker.enqueue(new ConnectorManagerProcessInvoker.Result(
                0,
                "State : Ready\nLastTaskResult : 0\n",
                ""));
        var credentialUpdater = new FakeCredentialUpdater();
        credentialUpdater.result = new ConnectorManagerProcessInvoker.Result(4, "", "");
        var service = new ConnectorManagerService(
                directory,
                "powershell.exe",
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable(),
                new ConnectorManagerCredentialTargetResolver(),
                credentialUpdater);
        String secret = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";

        var result = service.updateCredential(
                new ConnectorManagerCredentialUpdateRequest(source, secret));

        assertThat(result.success()).isFalse();
        assertThat(result.message())
                .contains("restauração automática do cofre não pôde ser confirmada")
                .contains("Não sincronize");
        assertThat(result.toString()).doesNotContain(secret);
    }

    private void writeInstalledProfile(java.util.UUID sourceId) throws Exception {
        Files.writeString(directory.resolve("connector.properties"), """
                version=1
                profiles=finemp
                poll-seconds=5
                profile.finemp.source-id=%s
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                profile.finemp.identity-establishment-column=CODIGOESTAB
                profile.finemp.identity-establishment-value=1
                """.formatted(sourceId));
    }

    private ConnectorManagerInstallRequest installationFiles() throws Exception {
        Path java = Files.writeString(directory.resolve("java.exe"), "synthetic");
        Path jar = Files.writeString(directory.resolve("connector.jar"), "synthetic");
        Path config = Files.writeString(directory.resolve("connector.properties"), "synthetic");
        return new ConnectorManagerInstallRequest(java, jar, config);
    }

    private void legacyRuntime() throws Exception {
        Files.writeString(directory.resolve("connector-windows-control.ps1"), "# synthetic");
        Files.writeString(directory.resolve("connector-windows-run.ps1"), "# synthetic");
        Files.writeString(directory.resolve("connector-windows-runtime.json"), "{}");
    }

    private void partialRuntime() throws Exception {
        legacyRuntime();
        Files.writeString(directory.resolve("connector-windows-installation.pending"), "version=1");
        Files.deleteIfExists(directory.resolve("connector-windows-installation.complete"));
    }

    private void installedRuntime() throws Exception {
        legacyRuntime();
        Files.deleteIfExists(directory.resolve("connector-windows-installation.pending"));
        Files.writeString(directory.resolve("connector-windows-installation.complete"), "version=1");
    }

    private static final class FakeCredentialUpdater implements ConnectorManagerCredentialUpdater {
        final List<ConnectorManagerCredentialTarget> targets = new ArrayList<>();
        final List<String> secrets = new ArrayList<>();
        ConnectorManagerProcessInvoker.Result result =
                new ConnectorManagerProcessInvoker.Result(0, "", "");

        @Override
        public ConnectorManagerProcessInvoker.Result update(
                ConnectorManagerCredentialTarget target,
                String connectorCredential) {
            targets.add(target);
            secrets.add(connectorCredential);
            return result;
        }
    }

    private static final class FakeConnectionProfileInstaller
            implements ConnectorManagerConnectionProfileInstaller {
        final List<ConnectorManagerProfileEditor.ConnectionProfileChange> changes = new ArrayList<>();
        ConnectorManagerProcessInvoker.Result result =
                new ConnectorManagerProcessInvoker.Result(0, "", "");

        @Override
        public ConnectorManagerProcessInvoker.Result install(
                ConnectorManagerProfileEditor.ConnectionProfileChange change) {
            changes.add(change);
            return result;
        }
    }

    private static final class FakeProfileInstaller implements ConnectorManagerProfileInstaller {
        final List<ConnectorManagerProfileEditor.ProfileChange> changes = new ArrayList<>();
        ConnectorManagerProcessInvoker.Result result =
                new ConnectorManagerProcessInvoker.Result(0, "", "");

        @Override
        public ConnectorManagerProcessInvoker.Result install(
                ConnectorManagerProfileEditor.ProfileChange change) {
            changes.add(change);
            return result;
        }
    }

    private final class FakeInstaller implements ConnectorManagerInstaller {
        final List<ConnectorManagerInstallRequest> requests = new ArrayList<>();
        ThrowingRunnable onInstall;

        @Override
        public ConnectorManagerProcessInvoker.Result install(ConnectorManagerInstallRequest request) {
            requests.add(request);
            if (onInstall != null) {
                try {
                    onInstall.run();
                } catch (Exception failure) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }
            }
            return new ConnectorManagerProcessInvoker.Result(0, "", "");
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static final class FakeInvoker implements ConnectorManagerProcessInvoker {
        final List<List<String>> commands = new ArrayList<>();
        final ArrayDeque<Result> queued = new ArrayDeque<>();
        Result next = new Result(0, "", "");

        void enqueue(Result result) {
            queued.addLast(result);
        }

        @Override
        public Result invoke(List<String> command) {
            commands.add(List.copyOf(command));
            return queued.isEmpty() ? next : queued.removeFirst();
        }
    }
}
