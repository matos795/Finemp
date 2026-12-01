package com.finemp.connector.manager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

final class ConnectorManagerService {
    private static final String CONTROL = "connector-windows-control.ps1";
    private static final String RUNNER = "connector-windows-run.ps1";
    private static final String RUNTIME = "connector-windows-runtime.json";
    private static final String INSTALLATION_MARKER = "connector-windows-installation.complete";

    private final Path runtimeRoot;
    private final String powershellExecutable;
    private final ConnectorManagerProcessInvoker invoker;
    private final ConnectorManagerInstaller installer;

    ConnectorManagerService(Path runtimeRoot, String powershellExecutable, ConnectorManagerProcessInvoker invoker) {
        this(runtimeRoot, powershellExecutable, invoker, ConnectorManagerInstaller.unavailable());
    }

    ConnectorManagerService(
            Path runtimeRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerInstaller installer) {
        if (runtimeRoot == null
                || powershellExecutable == null
                || powershellExecutable.isBlank()
                || invoker == null
                || installer == null) {
            throw new IllegalArgumentException("Invalid Connector Manager local configuration.");
        }
        this.runtimeRoot = runtimeRoot.toAbsolutePath().normalize();
        this.powershellExecutable = powershellExecutable;
        this.invoker = invoker;
        this.installer = installer;
    }

    static ConnectorManagerService system(Path runtimeRoot, Path powershellExecutable, Path distributionRoot) {
        if (powershellExecutable == null || distributionRoot == null) {
            throw new IllegalArgumentException("Invalid Connector Manager paths.");
        }
        var normalizedPowershell = powershellExecutable.toAbsolutePath().normalize();
        var invoker = ConnectorManagerProcessInvoker.system();
        return new ConnectorManagerService(
                runtimeRoot,
                normalizedPowershell.toString(),
                invoker,
                ConnectorManagerInstaller.system(
                        normalizedPowershell,
                        distributionRoot.toAbsolutePath().normalize()
                                .resolve("windows")
                                .resolve("connector-windows-install.ps1"),
                        distributionRoot.toAbsolutePath().normalize()
                                .resolve("windows")
                                .resolve("connector-manager-stage-secrets.ps1"),
                        invoker,
                        ConnectorManagerProcessInvoker.installationSystem()));
    }

    Path runtimeRoot() {
        return runtimeRoot;
    }

    ConnectorManagerStatus status() {
        if (!runtimeFilesPresent()) {
            return new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot);
        }

        var result = invoker.invoke(List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-File", runtimeRoot.resolve(CONTROL).toString(),
                "-Action", "Status"));

        if (result.exitCode() != 0) {
            var state = Files.isRegularFile(runtimeRoot.resolve(INSTALLATION_MARKER))
                    ? ConnectorManagerStatus.State.STATUS_UNAVAILABLE
                    : ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE;
            return new ConnectorManagerStatus(state, null, null, runtimeRoot);
        }

        String taskState = knownField(result.stdout(), "State");
        String lastRunTime = knownField(result.stdout(), "LastRunTime");
        Long lastTaskResult = unsignedTaskResultField(result.stdout(), "LastTaskResult");

        var state = classify(taskState, lastTaskResult);
        return new ConnectorManagerStatus(state, lastRunTime, lastTaskResult, runtimeRoot);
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
                    new ConnectorManagerStatus(
                            ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot));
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
                    new ConnectorManagerStatus(
                            ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot));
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
                    new ConnectorManagerStatus(
                            ConnectorManagerStatus.State.NOT_INSTALLED, null, null, runtimeRoot));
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
