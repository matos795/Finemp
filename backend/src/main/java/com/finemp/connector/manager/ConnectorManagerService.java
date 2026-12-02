package com.finemp.connector.manager;

import com.finemp.connector.agent.ConnectorLocalConfiguration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

final class ConnectorManagerService {
    private static final String CONTROL = "connector-windows-control.ps1";
    private static final String RUNNER = "connector-windows-run.ps1";
    private static final String RUNTIME = "connector-windows-runtime.json";
    private static final String INSTALLATION_MARKER = "connector-windows-installation.complete";
    private static final String INSTALLATION_PENDING_MARKER = "connector-windows-installation.pending";
    private static final String PROPERTIES = "connector.properties";

    private final Path runtimeRoot;
    private final String powershellExecutable;
    private final ConnectorManagerProcessInvoker invoker;
    private final ConnectorManagerInstaller installer;
    private final ConnectorManagerUpdater updater;
    private final ConnectorManagerProfileEditor profileEditor;
    private final ConnectorManagerProfileInstaller profileInstaller;
    private final ConnectorManagerConnectionProfileInstaller connectionProfileInstaller;
    private final ConnectorManagerCredentialTargetResolver credentialTargetResolver;
    private final ConnectorManagerCredentialUpdater credentialUpdater;

    ConnectorManagerService(Path runtimeRoot, String powershellExecutable, ConnectorManagerProcessInvoker invoker) {
        this(
                runtimeRoot,
                powershellExecutable,
                invoker,
                ConnectorManagerInstaller.unavailable(),
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable());
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer) {
        this(
                runtimeRoot,
                powershellExecutable,
                invoker,
                installer,
                ConnectorManagerUpdater.unavailable(),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable());
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer,
            ConnectorManagerUpdater updater) {
        this(
                runtimeRoot,
                powershellExecutable,
                invoker,
                installer,
                updater,
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.unavailable());
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer,
            ConnectorManagerUpdater updater,
            ConnectorManagerProfileEditor profileEditor,
            ConnectorManagerProfileInstaller profileInstaller) {
        this(
                runtimeRoot,
                powershellExecutable,
                invoker,
                installer,
                updater,
                profileEditor,
                profileInstaller,
                new ConnectorManagerCredentialTargetResolver(),
                ConnectorManagerCredentialUpdater.unavailable());
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer,
            ConnectorManagerUpdater updater,
            ConnectorManagerProfileEditor profileEditor,
            ConnectorManagerProfileInstaller profileInstaller,
            ConnectorManagerCredentialTargetResolver credentialTargetResolver,
            ConnectorManagerCredentialUpdater credentialUpdater) {
        this(
                runtimeRoot,
                powershellExecutable,
                invoker,
                installer,
                updater,
                profileEditor,
                profileInstaller,
                ConnectorManagerConnectionProfileInstaller.unavailable(),
                credentialTargetResolver,
                credentialUpdater);
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer,
            ConnectorManagerUpdater updater,
            ConnectorManagerProfileEditor profileEditor,
            ConnectorManagerProfileInstaller profileInstaller,
            ConnectorManagerConnectionProfileInstaller connectionProfileInstaller,
            ConnectorManagerCredentialTargetResolver credentialTargetResolver,
            ConnectorManagerCredentialUpdater credentialUpdater) {
        if (runtimeRoot == null
                || powershellExecutable == null
                || powershellExecutable.isBlank()
                || invoker == null
                || installer == null
                || updater == null
                || profileEditor == null
                || profileInstaller == null
                || connectionProfileInstaller == null
                || credentialTargetResolver == null
                || credentialUpdater == null) {
            throw new IllegalArgumentException("Invalid Connector Manager local configuration.");
        }
        this.runtimeRoot = runtimeRoot.toAbsolutePath().normalize();
        this.powershellExecutable = powershellExecutable;
        this.invoker = invoker;
        this.installer = installer;
        this.updater = updater;
        this.profileEditor = profileEditor;
        this.profileInstaller = profileInstaller;
        this.connectionProfileInstaller = connectionProfileInstaller;
        this.credentialTargetResolver = credentialTargetResolver;
        this.credentialUpdater = credentialUpdater;
    }

    static ConnectorManagerService system(Path runtimeRoot, Path powershellExecutable, Path distributionRoot) {
        if (powershellExecutable == null || distributionRoot == null) {
            throw new IllegalArgumentException("Invalid Connector Manager paths.");
        }
        var normalizedPowershell = powershellExecutable.toAbsolutePath().normalize();
        var normalizedDistribution = distributionRoot.toAbsolutePath().normalize();
        var invoker = ConnectorManagerProcessInvoker.system();
        var elevatedInvoker = ConnectorManagerProcessInvoker.installationSystem();
        var secretStager = ConnectorManagerSecretStager.system(
                normalizedPowershell,
                normalizedDistribution.resolve("windows")
                        .resolve("connector-manager-stage-profile-secret.ps1"),
                invoker);
        var secretBundleStager = ConnectorManagerSecretBundleStager.system(
                normalizedPowershell,
                normalizedDistribution.resolve("windows")
                        .resolve("connector-manager-stage-profile-secrets.ps1"),
                invoker);
        return new ConnectorManagerService(
                runtimeRoot,
                normalizedPowershell.toString(),
                invoker,
                ConnectorManagerInstaller.system(
                        normalizedPowershell,
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-windows-install.ps1"),
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-manager-stage-secrets.ps1"),
                        invoker,
                        elevatedInvoker),
                ConnectorManagerUpdater.system(
                        normalizedPowershell,
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-windows-update.ps1"),
                        runtimeRoot,
                        elevatedInvoker),
                new ConnectorManagerProfileEditor(),
                ConnectorManagerProfileInstaller.system(
                        normalizedPowershell,
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-windows-add-profile.ps1"),
                        runtimeRoot,
                        secretStager,
                        elevatedInvoker),
                ConnectorManagerConnectionProfileInstaller.system(
                        normalizedPowershell,
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-windows-add-profile.ps1"),
                        runtimeRoot,
                        secretBundleStager,
                        elevatedInvoker),
                new ConnectorManagerCredentialTargetResolver(),
                ConnectorManagerCredentialUpdater.system(
                        normalizedPowershell,
                        normalizedDistribution.resolve("windows")
                                .resolve("connector-windows-update-profile-secret.ps1"),
                        runtimeRoot,
                        secretStager,
                        elevatedInvoker));
    }

    Path runtimeRoot() {
        return runtimeRoot;
    }

    ConnectorManagerRuntimeDiagnostics runtimeDiagnostics() {
        return new ConnectorManagerRuntimeDiagnosticsReader(runtimeRoot).read();
    }

    ConnectorManagerStatus status() {
        if (!runtimeFilesPresent()) {
            return new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot);
        }

        boolean installationPending = Files.isRegularFile(runtimeRoot.resolve(INSTALLATION_PENDING_MARKER))
                && !Files.isRegularFile(runtimeRoot.resolve(INSTALLATION_MARKER));
        if (installationPending) {
            return new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE, null, null, runtimeRoot);
        }

        var result = invoker.invoke(List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-File", runtimeRoot.resolve(CONTROL).toString(),
                "-Action", "Status"));

        if (result.exitCode() != 0) {
            return new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.STATUS_UNAVAILABLE, null, null, runtimeRoot);
        }

        String taskState = knownField(result.stdout(), "State");
        String lastRunTime = knownField(result.stdout(), "LastRunTime");
        Long lastTaskResult = unsignedTaskResultField(result.stdout(), "LastTaskResult");

        var state = classify(taskState, lastTaskResult);
        return new ConnectorManagerStatus(state, lastRunTime, lastTaskResult, runtimeRoot);
    }

    ConnectorManagerConfiguredSources configuredSources() {
        Path configPath = runtimeRoot.resolve(PROPERTIES);
        if (!Files.isRegularFile(configPath)) {
            return ConnectorManagerConfiguredSources.unavailable();
        }

        try {
            var configuration = ConnectorLocalConfiguration.load(configPath);
            var sources = configuration.profiles().stream()
                    .map(profile -> new ConnectorManagerConfiguredSource(
                            profile.sourceId(),
                            profile.origin().getHost()))
                    .toList();
            return new ConnectorManagerConfiguredSources(
                    true,
                    sources,
                    sources.size() == 1
                            ? "1 fonte configurada."
                            : sources.size() + " fontes configuradas.");
        } catch (RuntimeException invalid) {
            return ConnectorManagerConfiguredSources.unavailable();
        }
    }

    ConnectorManagerLifecycleResult changeRuntimeState(ConnectorManagerLifecycleAction action) {
        if (action == null) {
            throw new IllegalArgumentException("Lifecycle action is required.");
        }

        if (!runtimeFilesPresent()) {
            var status = new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot);
            return new ConnectorManagerLifecycleResult(
                    false,
                    "O runtime do FINEMP Connector não está instalado neste computador.",
                    status);
        }

        var actionResult = invoker.invoke(List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-File", runtimeRoot.resolve(CONTROL).toString(),
                "-Action", action.scriptValue()));

        if (actionResult.exitCode() == 0 && action == ConnectorManagerLifecycleAction.UNINSTALL) {
            var uninstalled = new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot);
            return new ConnectorManagerLifecycleResult(
                    true,
                    "Runtime desinstalado. Configuração, secrets e logs locais foram preservados.",
                    uninstalled);
        }

        var observedStatus = status();
        if (actionResult.exitCode() == 0) {
            return new ConnectorManagerLifecycleResult(
                    true,
                    "Comando enviado ao Connector.",
                    observedStatus);
        }

        return new ConnectorManagerLifecycleResult(
                false,
                "Não foi possível alterar o estado do Connector.",
                observedStatus);
    }

    ConnectorManagerInstallResult installRuntime(ConnectorManagerInstallRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Installation request is required.");
        }

        var existingStatus = status();
        if (existingStatus.state() != ConnectorManagerStatus.State.NOT_INSTALLED
                && existingStatus.state() != ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O runtime já está instalado. Use o procedimento oficial de atualização para substituir a distribuição.",
                    existingStatus);
        }

        if (!Files.isRegularFile(request.javaExePath())
                || !Files.isRegularFile(request.connectorJarPath())
                || !Files.isRegularFile(request.configPath())) {
            return new ConnectorManagerInstallResult(
                    false,
                    "Selecione arquivos locais válidos para Java 21, Connector JAR e connector.properties.",
                    existingStatus);
        }

        var javaProbe = invoker.invoke(List.of(request.javaExePath().toString(), "-version"));
        String javaVersion = (javaProbe.stdout() == null ? "" : javaProbe.stdout())
                + "\n"
                + (javaProbe.stderr() == null ? "" : javaProbe.stderr());
        boolean java21 = javaVersion.contains("version \"21.") || javaVersion.contains("version \"21\"");
        if (javaProbe.exitCode() != 0 || !java21) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O caminho informado não aponta para um Java 21 válido.",
                    existingStatus);
        }

        var validation = invoker.invoke(List.of(
                request.javaExePath().toString(),
                "-jar",
                request.connectorJarPath().toString(),
                "--validate",
                request.configPath().toString()));
        if (validation.exitCode() != 0) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O Connector recusou a configuração selecionada. Corrija o connector.properties antes de instalar.",
                    existingStatus);
        }

        var installation = installer.install(request);
        var observedStatus = status();

        if (installation.exitCode() != 0) {
            return new ConnectorManagerInstallResult(
                    false,
                    "A instalação do runtime não foi concluída.",
                    observedStatus);
        }

        if (observedStatus.state() != ConnectorManagerStatus.State.RUNNING) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O runtime foi instalado, mas não ficou em execução. Consulte o status local.",
                    observedStatus);
        }

        return new ConnectorManagerInstallResult(
                true,
                "Runtime instalado e em execução.",
                observedStatus);
    }

    ConnectorManagerUpdateResult updateRuntime(ConnectorManagerUpdateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Update request is required.");
        }

        var existingStatus = status();
        if (existingStatus.state() == ConnectorManagerStatus.State.NOT_INSTALLED
                || existingStatus.state() == ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "O runtime precisa estar instalado antes de ser atualizado.",
                    existingStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.STATUS_UNAVAILABLE
                || existingStatus.state() == ConnectorManagerStatus.State.UNKNOWN) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "Não foi possível confirmar o estado do runtime. Abra o Manager como administrador e tente novamente.",
                    existingStatus);
        }

        if (!Files.isRegularFile(request.connectorJarPath())) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "Selecione um Connector JAR local válido.",
                    existingStatus);
        }

        var update = updater.update(request);
        var observedStatus = status();

        if (update.exitCode() == 5) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "Selecione o Connector JAR que veio no mesmo pacote deste Connector Manager.",
                    observedStatus);
        }
        if (update.exitCode() != 0) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "A atualização não foi concluída. O runtime anterior foi preservado ou restaurado.",
                    observedStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.RUNNING) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "O runtime foi atualizado, mas não voltou a executar. Consulte o status local.",
                    observedStatus);
        }

        if (existingStatus.state() != ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.STOPPED
                && observedStatus.state() != ConnectorManagerStatus.State.FAILED) {
            return new ConnectorManagerUpdateResult(
                    false,
                    "O runtime foi atualizado, mas não foi possível confirmar o estado parado.",
                    observedStatus);
        }

        return new ConnectorManagerUpdateResult(
                true,
                existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                        ? "Runtime atualizado e em execução."
                        : "Runtime atualizado. O estado parado foi preservado.",
                observedStatus);
    }

    ConnectorManagerAddProfileResult addProfile(ConnectorManagerAddProfileRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Add-profile request is required.");
        }

        var existingStatus = status();
        if (existingStatus.state() == ConnectorManagerStatus.State.NOT_INSTALLED
                || existingStatus.state() == ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Instale o runtime do FINEMP Connector antes de adicionar outra empresa.",
                    existingStatus);
        }
        if (existingStatus.state() == ConnectorManagerStatus.State.STATUS_UNAVAILABLE
                || existingStatus.state() == ConnectorManagerStatus.State.UNKNOWN) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Não foi possível confirmar o runtime. Abra o Manager como administrador e tente novamente.",
                    existingStatus);
        }

        Path configPath = runtimeRoot.resolve(PROPERTIES);
        if (!Files.isRegularFile(configPath)) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A configuração instalada do Connector não foi encontrada.",
                    existingStatus);
        }

        ConnectorManagerProfileEditor.ProfileChange change;
        try {
            change = profileEditor.prepare(configPath, request);
        } catch (IllegalArgumentException invalid) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Não foi possível preparar a nova empresa. Confira a fonte selecionada e a configuração local.",
                    existingStatus);
        }

        var installation = profileInstaller.install(change);
        var observedStatus = status();
        if (installation.exitCode() == 4) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova empresa não foi concluída e a restauração automática não pôde ser confirmada. Não sincronize até revisar o runtime local.",
                    observedStatus);
        }
        if (installation.exitCode() != 0) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova empresa não foi adicionada. A configuração anterior foi preservada ou restaurada.",
                    observedStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.RUNNING) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova empresa foi aplicada, mas o Connector não voltou a executar. Revise o status local.",
                    observedStatus);
        }

        if (existingStatus.state() != ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.STOPPED
                && observedStatus.state() != ConnectorManagerStatus.State.FAILED) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova empresa foi aplicada, mas não foi possível confirmar o estado parado do Connector.",
                    observedStatus);
        }

        return new ConnectorManagerAddProfileResult(
                true,
                existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                        ? "Empresa adicionada ao Connector e runtime em execução."
                        : "Empresa adicionada ao Connector. O estado parado foi preservado.",
                observedStatus);
    }

    ConnectorManagerAddProfileResult addConnectionProfile(
            ConnectorManagerAddConnectionProfileRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Add-connection-profile request is required.");
        }

        var existingStatus = status();
        if (existingStatus.state() == ConnectorManagerStatus.State.NOT_INSTALLED
                || existingStatus.state() == ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Instale o runtime do FINEMP Connector antes de adicionar outra empresa.",
                    existingStatus);
        }
        if (existingStatus.state() == ConnectorManagerStatus.State.STATUS_UNAVAILABLE
                || existingStatus.state() == ConnectorManagerStatus.State.UNKNOWN) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Não foi possível confirmar o runtime. Abra o Manager como administrador e tente novamente.",
                    existingStatus);
        }

        Path configPath = runtimeRoot.resolve(PROPERTIES);
        if (!Files.isRegularFile(configPath)) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A configuração instalada do Connector não foi encontrada.",
                    existingStatus);
        }

        ConnectorManagerProfileEditor.ConnectionProfileChange change;
        try {
            change = profileEditor.prepareNewConnection(configPath, request);
        } catch (IllegalArgumentException invalid) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "Não foi possível preparar a nova conexão. Confira a fonte e os dados locais do Firebird.",
                    existingStatus);
        }

        var installation = connectionProfileInstaller.install(change);
        var observedStatus = status();
        if (installation.exitCode() == 4) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova conexão não foi concluída e a restauração automática não pôde ser confirmada. Não sincronize até revisar o runtime local.",
                    observedStatus);
        }
        if (installation.exitCode() != 0) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova conexão Firebird não foi adicionada. A configuração anterior foi preservada ou restaurada.",
                    observedStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.RUNNING) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova conexão foi aplicada, mas o Connector não voltou a executar. Revise o status local.",
                    observedStatus);
        }

        if (existingStatus.state() != ConnectorManagerStatus.State.RUNNING
                && observedStatus.state() != ConnectorManagerStatus.State.STOPPED
                && observedStatus.state() != ConnectorManagerStatus.State.FAILED) {
            return new ConnectorManagerAddProfileResult(
                    false,
                    "A nova conexão foi aplicada, mas não foi possível confirmar o estado parado do Connector.",
                    observedStatus);
        }

        return new ConnectorManagerAddProfileResult(
                true,
                existingStatus.state() == ConnectorManagerStatus.State.RUNNING
                        ? "Empresa adicionada com nova conexão Firebird e runtime em execução."
                        : "Empresa adicionada com nova conexão Firebird. O estado parado foi preservado.",
                observedStatus);
    }

    ConnectorManagerCredentialUpdateResult updateCredential(
            ConnectorManagerCredentialUpdateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Credential update request is required.");
        }

        var existingStatus = status();
        if (existingStatus.state() == ConnectorManagerStatus.State.NOT_INSTALLED
                || existingStatus.state() == ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "Instale o runtime do FINEMP Connector antes de atualizar uma credencial.",
                    existingStatus);
        }
        if (existingStatus.state() == ConnectorManagerStatus.State.STATUS_UNAVAILABLE
                || existingStatus.state() == ConnectorManagerStatus.State.UNKNOWN) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "Não foi possível confirmar o runtime. Abra o Manager como administrador e tente novamente.",
                    existingStatus);
        }

        Path configPath = runtimeRoot.resolve(PROPERTIES);
        ConnectorManagerCredentialTarget target;
        try {
            target = credentialTargetResolver.resolve(configPath, request.sourceId());
        } catch (IllegalArgumentException invalid) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "A fonte selecionada não está configurada neste Connector. Atualize a lista de fontes e tente novamente.",
                    existingStatus);
        }

        var update = credentialUpdater.update(target, request.connectorCredential());
        var observedStatus = status();

        if (update.exitCode() == 4) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "A credencial não foi concluída e a restauração automática do cofre não pôde ser confirmada. Não sincronize até revisar o runtime local.",
                    observedStatus);
        }
        if (update.exitCode() != 0) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "A credencial local não foi atualizada. O cofre anterior foi preservado ou restaurado.",
                    observedStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.RUNNING) {
            if (observedStatus.state() != ConnectorManagerStatus.State.RUNNING) {
                return new ConnectorManagerCredentialUpdateResult(
                        false,
                        "A credencial foi atualizada, mas o Connector não voltou a executar. Revise o status local.",
                        observedStatus);
            }
            return new ConnectorManagerCredentialUpdateResult(
                    true,
                    "Credencial atualizada e Connector em execução.",
                    observedStatus);
        }

        if (existingStatus.state() == ConnectorManagerStatus.State.FAILED) {
            var recovery = invoker.invoke(List.of(
                    powershellExecutable,
                    "-NoProfile",
                    "-NonInteractive",
                    "-ExecutionPolicy", "Bypass",
                    "-File", runtimeRoot.resolve(CONTROL).toString(),
                    "-Action", ConnectorManagerLifecycleAction.START.scriptValue()));
            var recoveredStatus = status();

            if (recovery.exitCode() != 0
                    || recoveredStatus.state() != ConnectorManagerStatus.State.RUNNING) {
                return new ConnectorManagerCredentialUpdateResult(
                        false,
                        "A credencial foi atualizada, mas o Connector não voltou a executar. Use Iniciar e revise o status local.",
                        recoveredStatus);
            }

            return new ConnectorManagerCredentialUpdateResult(
                    true,
                    "Credencial atualizada e Connector recuperado em execução.",
                    recoveredStatus);
        }

        if (observedStatus.state() != ConnectorManagerStatus.State.STOPPED) {
            return new ConnectorManagerCredentialUpdateResult(
                    false,
                    "A credencial foi atualizada, mas não foi possível confirmar o estado parado do Connector.",
                    observedStatus);
        }

        return new ConnectorManagerCredentialUpdateResult(
                true,
                "Credencial atualizada. O estado parado foi preservado.",
                observedStatus);
    }

    ConnectorManagerActionResult validateInstalledConfiguration() {
        if (!runtimeFilesPresent()) {
            return new ConnectorManagerActionResult(
                    false,
                    "O runtime do FINEMP Connector não está instalado neste computador.");
        }

        var result = invoker.invoke(List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-File", runtimeRoot.resolve(RUNNER).toString(),
                "-RuntimeConfigPath", runtimeRoot.resolve(RUNTIME).toString(),
                "-ValidateOnly"));

        if (result.exitCode() == 0) {
            return new ConnectorManagerActionResult(true, "Configuração local válida.");
        }

        return new ConnectorManagerActionResult(
                false,
                "Não foi possível validar a configuração instalada do Connector.");
    }

    private boolean runtimeFilesPresent() {
        return Files.isRegularFile(runtimeRoot.resolve(CONTROL))
                && Files.isRegularFile(runtimeRoot.resolve(RUNNER))
                && Files.isRegularFile(runtimeRoot.resolve(RUNTIME));
    }

    private static ConnectorManagerStatus.State classify(String rawState, Long lastTaskResult) {
        if (rawState == null) {
            return ConnectorManagerStatus.State.UNKNOWN;
        }

        return switch (rawState.trim().toLowerCase(Locale.ROOT)) {
            case "notinstalled" -> ConnectorManagerStatus.State.NOT_INSTALLED;
            case "running" -> ConnectorManagerStatus.State.RUNNING;
            case "ready", "disabled" ->
                    lastTaskResult != null && lastTaskResult != 0
                            ? ConnectorManagerStatus.State.FAILED
                            : ConnectorManagerStatus.State.STOPPED;
            default -> ConnectorManagerStatus.State.UNKNOWN;
        };
    }

    private static String knownField(String output, String field) {
        if (output == null || output.isBlank()) {
            return null;
        }

        for (String line : output.lines().toList()) {
            int separator = line.indexOf(':');
            if (separator < 0) {
                continue;
            }

            String name = line.substring(0, separator).trim();
            if (!field.equals(name)) {
                continue;
            }

            String value = line.substring(separator + 1).trim();
            if (value.length() > 128 || value.indexOf('\0') >= 0) {
                return null;
            }
            return value.isBlank() ? null : value;
        }
        return null;
    }

    private static Long unsignedTaskResultField(String output, String field) {
        String value = knownField(output, field);
        if (value == null || !value.matches("\\d{1,10}")) {
            return null;
        }

        try {
            long parsed = Long.parseLong(value);
            return parsed <= 0xFFFF_FFFFL ? parsed : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
}
