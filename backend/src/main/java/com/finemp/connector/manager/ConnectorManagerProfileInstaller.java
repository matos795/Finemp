package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

interface ConnectorManagerProfileInstaller {

    ConnectorManagerProcessInvoker.Result install(
            Path configPath,
            ConnectorManagerProfileEditor.ProfileChange change);

    static ConnectorManagerProfileInstaller unavailable() {
        return (configPath, change) -> new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerProfileInstaller system(
            Path powershellExecutable,
            Path stageSecretScript,
            Path addProfileScript,
            Path runtimeRoot,
            ConnectorManagerProcessInvoker stagingInvoker,
            ConnectorManagerProcessInvoker elevatedInvoker) {

        if (powershellExecutable == null
                || stageSecretScript == null
                || addProfileScript == null
                || runtimeRoot == null
                || stagingInvoker == null
                || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid profile installer configuration.");
        }

        var powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        var stager = stageSecretScript.toAbsolutePath().normalize().toString();
        var installer = addProfileScript.toAbsolutePath().normalize().toString();
        var root = runtimeRoot.toAbsolutePath().normalize().toString();

        return (configPath, change) -> {
            if (configPath == null || change == null || !Files.isRegularFile(configPath)) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            }

            Path sealedSecret = null;
            try {
                sealedSecret = Files.createTempFile("finemp-connector-profile-", ".clixml")
                        .toAbsolutePath()
                        .normalize();

                var staged = stagingInvoker.invoke(
                        List.of(
                                powershell,
                                "-NoProfile",
                                "-NonInteractive",
                                "-ExecutionPolicy", "Bypass",
                                "-File", stager,
                                "-SecretName", change.tokenReference(),
                                "-OutputPath", sealedSecret.toString()),
                        Map.of(change.tokenReference(), change.connectorCredential()));

                if (staged.exitCode() != 0) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }

                var elevated = elevatedInvoker.invoke(List.of(
                        powershell,
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-Command",
                        elevatedCommand(
                                powershell,
                                installer,
                                root,
                                configPath.toAbsolutePath().normalize().toString(),
                                sealedSecret.toString())));

                return elevated.exitCode() == 0
                        ? new ConnectorManagerProcessInvoker.Result(0, "", "")
                        : new ConnectorManagerProcessInvoker.Result(3, "", "");
            } catch (IOException unavailable) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            } finally {
                if (sealedSecret != null) {
                    try {
                        Files.deleteIfExists(sealedSecret);
                    } catch (IOException ignored) {
                        // DPAPI-encrypted temporary content; cleanup is best effort.
                    }
                }
            }
        };
    }

    private static String elevatedCommand(
            String powershell,
            String addProfileScript,
            String runtimeRoot,
            String configPath,
            String sealedSecretPath) {

        return "$childArgs=@("
                + "'-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(addProfileScript) + ","
                + "'-RuntimeRoot'," + quotedArgument(runtimeRoot) + ","
                + "'-ConfigPath'," + quotedArgument(configPath) + ","
                + "'-SealedSecretPath'," + quotedArgument(sealedSecretPath)
                + ");"
                + "$p=Start-Process -FilePath " + psLiteral(powershell)
                + " -ArgumentList $childArgs -Verb RunAs -Wait -PassThru;"
                + "exit $p.ExitCode";
    }

    private static String quotedArgument(String value) {
        return psLiteral("\"" + value.replace("\"", "\"\"") + "\"");
    }

    private static String psLiteral(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
