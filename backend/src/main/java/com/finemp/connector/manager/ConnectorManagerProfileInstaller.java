package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

interface ConnectorManagerProfileInstaller {

    ConnectorManagerProcessInvoker.Result install(
            ConnectorManagerProfileEditor.ProfileChange change);

    static ConnectorManagerProfileInstaller unavailable() {
        return change -> new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerProfileInstaller system(
            Path powershellExecutable,
            Path applyScript,
            Path runtimeRoot,
            ConnectorManagerSecretStager secretStager,
            ConnectorManagerProcessInvoker elevatedInvoker) {
        if (powershellExecutable == null
                || applyScript == null
                || runtimeRoot == null
                || secretStager == null
                || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid profile installer configuration.");
        }

        String powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        String script = applyScript.toAbsolutePath().normalize().toString();
        String root = runtimeRoot.toAbsolutePath().normalize().toString();

        return change -> {
            if (change == null) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            }

            Path candidate = null;
            ConnectorManagerSecretStager.StagedSecret staged = null;
            try {
                candidate = Files.createTempFile("finemp-connector-profile-", ".properties")
                        .toAbsolutePath()
                        .normalize();
                Files.writeString(
                        candidate,
                        change.propertiesContent(),
                        StandardCharsets.UTF_8);

                var stagedResult = secretStager.stage(
                        change.tokenReference(),
                        change.connectorCredential());
                if (stagedResult.isEmpty()) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }
                staged = stagedResult.orElseThrow();

                String command = elevatedCommand(
                        powershell,
                        script,
                        root,
                        candidate,
                        staged.path());
                var elevated = elevatedInvoker.invoke(List.of(
                        powershell,
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-Command", command));

                if (elevated.exitCode() == 0) {
                    return new ConnectorManagerProcessInvoker.Result(0, "", "");
                }
                return new ConnectorManagerProcessInvoker.Result(
                        elevated.exitCode() == 4 ? 4 : 3,
                        "",
                        "");
            } catch (IOException unavailable) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            } finally {
                if (staged != null) {
                    staged.close();
                }
                if (candidate != null) {
                    try {
                        Files.deleteIfExists(candidate);
                    } catch (IOException ignored) {
                        // Candidate contains no secret values; cleanup is best effort.
                    }
                }
            }
        };
    }

    private static String elevatedCommand(
            String powershell,
            String script,
            String runtimeRoot,
            Path candidate,
            Path stagedSecret) {
        return "$childArgs=@("
                + "'-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(script) + ","
                + "'-CandidateConfigPath'," + quotedArgument(candidate.toString()) + ","
                + "'-StagedSecretPath'," + quotedArgument(stagedSecret.toString()) + ","
                + "'-RuntimeRoot'," + quotedArgument(runtimeRoot)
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
