package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class ConnectorManagerService {
    private static final String CONTROL = "connector-windows-control.ps1";
    private static final String RUNNER = "connector-windows-run.ps1";
    private static final String INSTALLER = "connector-windows-install.ps1";
    private static final String RUNTIME = "connector-windows-runtime.json";
    private static final String INSTALL_STATE = "connector-windows-install.state";
    private static final Pattern JAVA_21 = Pattern.compile("\\bversion\\s+\\\"21(?:\\.|\\\")");

    private final Path runtimeRoot;
    private final Path distributionRoot;
    private final String powershellExecutable;
    private final ConnectorManagerProcessInvoker invoker;
    private final ConnectorManagerProcessInvoker installationInvoker;

    ConnectorManagerService(Path runtimeRoot, String powershellExecutable, ConnectorManagerProcessInvoker invoker) {
        this(runtimeRoot, runtimeRoot, powershellExecutable, invoker, invoker);
    }

    ConnectorManagerService(
            Path runtimeRoot,
            Path distributionRoot,
            String powershellExecutable,
            ConnectorManagerProcessInvoker invoker,
            ConnectorManagerProcessInvoker installationInvoker) {
        if (runtimeRoot == null
                || distributionRoot == null
                || powershellExecutable == null
                || powershellExecutable.isBlank()
                || invoker == null
                || installationInvoker == null) {
            throw new IllegalArgumentException("Invalid Connector Manager local configuration.");
        }
        this.runtimeRoot = runtimeRoot.toAbsolutePath().normalize();
        this.distributionRoot = distributionRoot.toAbsolutePath().normalize();
        this.powershellExecutable = powershellExecutable;
        this.invoker = invoker;
        this.installationInvoker = installationInvoker;
    }

    static ConnectorManagerService system(Path runtimeRoot, Path powershellExecutable, Path distributionRoot) {
        if (powershellExecutable == null) {
            throw new IllegalArgumentException("Invalid PowerShell path.");
        }
        return new ConnectorManagerService(
                runtimeRoot,
                distributionRoot,
                powershellExecutable.toAbsolutePath().normalize().toString(),
                ConnectorManagerProcessInvoker.system(),
                ConnectorManagerProcessInvoker.installationSystem());
    }

    Path runtimeRoot() {
        return runtimeRoot;
    }

    Path distributionRoot() {
        return distributionRoot;
    }

    ConnectorManagerStatus status() {
        if (!runtimeFilesPresent() || pendingInstallation()) {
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
            return new ConnectorManagerStatus(
                    ConnectorManagerStatus.State.STATUS_UNAVAILABLE, null, null, runtimeRoot);
        }

        String taskState = knownField(result.stdout(), "State");
        String lastRunTime = knownField(result.stdout(), "LastRunTime");
        Long lastTaskResult = unsignedTaskResultField(result.stdout(), "LastTaskResult");

        var state = classify(taskState, lastTaskResult);
        return new ConnectorManagerStatus(state, lastRunTime, lastTaskResult, runtimeRoot);
    }

    ConnectorManagerInstallResult installRuntime(ConnectorManagerInstallRequest request) {
        if (runtimeFilesPresent() && !pendingInstallation()) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O runtime já está instalado. Use os controles de ciclo de vida.",
                    null);
        }
        if (!distributionFilesPresent(distributionRoot)) {
            return new ConnectorManagerInstallResult(
                    false,
                    "Distribuição incompleta do FINEMP Connector Manager.",
                    null);
        }
        if (request == null) {
            return invalidSelection();
        }

        Path java = existingFile(request.javaExePath());
        Path jar = existingFile(request.connectorJarPath());
        Path config = existingFile(request.configPath());
        if (java == null || jar == null || config == null) {
            return invalidSelection();
        }

        var javaProbe = invoker.invoke(List.of(java.toString(), "-version"));
        String versionOutput = safe(javaProbe.stdout()) + safe(javaProbe.stderr());
        if (javaProbe.exitCode() != 0 || !JAVA_21.matcher(versionOutput).find()) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O FINEMP Connector exige Java 21 no caminho selecionado.",
                    null);
        }

        var validation = invoker.invoke(List.of(
                java.toString(),
                "-jar",
                jar.toString(),
                "--validate",
                config.toString()));
        if (validation.exitCode() != 0) {
            return new ConnectorManagerInstallResult(
                    false,
                    "O Connector recusou a configuração selecionada.",
                    null);
        }

        Path installer = existingFile(distributionRoot.resolve("windows").resolve(INSTALLER));
        if (installer == null) {
            return new ConnectorManagerInstallResult(
                    false,
                    "Distribuição incompleta do FINEMP Connector Manager.",
                    null);
        }

        var installation = installationInvoker.invoke(ConnectorManagerInstallCommand.elevated(
                powershellExecutable,
                installer,
                java,
                jar,
                config,
                runtimeRoot));
        if (installation.exitCode() != 0) {
            return new ConnectorManagerInstallResult(
                    false,
                    "A instalação elevada do FINEMP Connector não foi concluída.",
                    status());
        }

        var observed = status();
        if (observed.state() == ConnectorManagerStatus.State.NOT_INSTALLED) {
            return new ConnectorManagerInstallResult(
                    false,
                    "A instalação terminou, mas o runtime não foi detectado.",
                    observed);
        }

        String message = observed.state() == ConnectorManagerStatus.State.RUNNING
                ? "FINEMP Connector instalado e executando."
                : "FINEMP Connector instalado. Estado local atualizado.";
        return new ConnectorManagerInstallResult(true, message, observed);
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

    private ConnectorManagerInstallResult invalidSelection() {
        return new ConnectorManagerInstallResult(
                false,
                "Selecione arquivos válidos para instalar o Connector.",
                null);
    }

    private boolean runtimeFilesPresent() {
        return Files.isRegularFile(runtimeRoot.resolve(CONTROL))
                && Files.isRegularFile(runtimeRoot.resolve(RUNNER))
                && Files.isRegularFile(runtimeRoot.resolve(RUNTIME));
    }

    private boolean pendingInstallation() {
        Path state = runtimeRoot.resolve(INSTALL_STATE);
        if (!Files.isRegularFile(state)) {
            return false;
        }
        try {
            return "pending".equalsIgnoreCase(Files.readString(state).trim());
        } catch (IOException unavailable) {
            // Fail conservative: an unreadable state marker never authorizes reinstall.
            return false;
        }
    }

    static boolean distributionFilesPresent(Path root) {
        if (root == null) {
            return false;
        }
        Path windows = root.toAbsolutePath().normalize().resolve("windows");
        return Files.isRegularFile(windows.resolve(INSTALLER))
                && Files.isRegularFile(windows.resolve(RUNNER))
                && Files.isRegularFile(windows.resolve(CONTROL));
    }

    private static Path existingFile(Path candidate) {
        if (candidate == null || !Files.isRegularFile(candidate)) {
            return null;
        }
        try {
            return candidate.toRealPath();
        } catch (IOException unavailable) {
            return null;
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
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
