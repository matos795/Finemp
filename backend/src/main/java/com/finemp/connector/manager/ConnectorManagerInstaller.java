package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

interface ConnectorManagerInstaller {

    ConnectorManagerProcessInvoker.Result install(ConnectorManagerInstallRequest request);

    static ConnectorManagerInstaller unavailable() {
        return request -> new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerInstaller system(
            Path powershellExecutable,
            Path installerScript,
            Path secretStagingScript,
            ConnectorManagerProcessInvoker stagingInvoker,
            ConnectorManagerProcessInvoker elevatedInvoker) {
        if (powershellExecutable == null
                || installerScript == null
                || secretStagingScript == null
                || stagingInvoker == null
                || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid elevated installer configuration.");
        }

        var powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        var installer = installerScript.toAbsolutePath().normalize().toString();
        var stager = secretStagingScript.toAbsolutePath().normalize().toString();

        return request -> {
            Path sealedSecrets = null;
            try {
                sealedSecrets = Files.createTempFile("finemp-connector-install-", ".clixml")
                        .toAbsolutePath()
                        .normalize();

                var staging = stagingInvoker.invoke(List.of(
                        powershell,
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-File", stager,
                        "-ConfigPath", request.configPath().toString(),
                        "-OutputPath", sealedSecrets.toString()));
                if (staging.exitCode() != 0) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }

                String command = elevatedCommand(powershell, installer, request, sealedSecrets);
                var elevated = elevatedInvoker.invoke(List.of(
                        powershell,
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-Command", command));
                return elevated.exitCode() == 0
                        ? new ConnectorManagerProcessInvoker.Result(0, "", "")
                        : new ConnectorManagerProcessInvoker.Result(3, "", "");
            } catch (IOException unavailable) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            } finally {
                if (sealedSecrets != null) {
                    try {
                        Files.deleteIfExists(sealedSecrets);
                    } catch (IOException ignored) {
                        // O conteúdo é DPAPI-encrypted; limpeza é best effort após a instalação.
                    }
                }
            }
        };
    }

    private static String elevatedCommand(
            String powershell,
            String installerScript,
            ConnectorManagerInstallRequest request,
            Path sealedSecretsPath) {
        return "$childArgs=@("
                + "'-NoProfile','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(installerScript) + ","
                + "'-JavaExePath'," + quotedArgument(request.javaExePath().toString()) + ","
                + "'-ConnectorJarPath'," + quotedArgument(request.connectorJarPath().toString()) + ","
                + "'-ConfigPath'," + quotedArgument(request.configPath().toString()) + ","
                + "'-SealedSecretsPath'," + quotedArgument(sealedSecretsPath.toString())
                + ");"
                + "$p=Start-Process -FilePath " + psLiteral(powershell)
                + " -ArgumentList $childArgs -Verb RunAs -Wait -PassThru;"
                + "exit $p.ExitCode";
    }

    /**
     * Start-Process joins ArgumentList into a command line. Preserve one path as
     * one child argument by carrying explicit double quotes inside the value.
     */
    private static String quotedArgument(String value) {
        return psLiteral("\"" + value.replace("\"", "\"\"") + "\"");
    }

    private static String psLiteral(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
