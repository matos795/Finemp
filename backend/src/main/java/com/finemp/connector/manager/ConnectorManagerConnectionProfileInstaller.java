package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

interface ConnectorManagerConnectionProfileInstaller {

    ConnectorManagerProcessInvoker.Result install(
            ConnectorManagerProfileEditor.ConnectionProfileChange change);

    static ConnectorManagerConnectionProfileInstaller unavailable() {
        return change -> new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerConnectionProfileInstaller system(
            Path powershellExecutable,
            Path applyScript,
            Path runtimeRoot,
            ConnectorManagerSecretBundleStager secretBundleStager,
            ConnectorManagerProcessInvoker elevatedInvoker) {
        if (powershellExecutable == null
                || applyScript == null
                || runtimeRoot == null
                || secretBundleStager == null
                || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid connection profile installer configuration.");
        }

        String powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        String script = applyScript.toAbsolutePath().normalize().toString();
        String root = runtimeRoot.toAbsolutePath().normalize().toString();

        return change -> {
            if (change == null) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            }

            Path candidate = null;
            ConnectorManagerSecretBundleStager.StagedSecretBundle staged = null;
            try {
                candidate = Files.createTempFile("finemp-connector-connection-profile-", ".properties")
                        .toAbsolutePath()
                        .normalize();
                Files.writeString(
                        candidate,
                        change.propertiesContent(),
                        StandardCharsets.UTF_8);

                var stagedResult = secretBundleStager.stage(change.secrets());
                if (stagedResult.isEmpty()) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }
                staged = stagedResult.orElseThrow();

                String command = elevatedCommand(
                        powershell,
                        script,
                        root,
                        candidate,
                        staged.path(),
                        change.sourceId().toString());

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
                        // Candidate contains references only; cleanup is best effort.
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
            Path stagedSecrets,
            String sourceId) {
        return "$childArgs=@("
                + "'-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(script) + ","
                + "'-CandidateConfigPath'," + quotedArgument(candidate.toString()) + ","
                + "'-StagedSecretPath'," + quotedArgument(stagedSecrets.toString()) + ","
                + "'-ProbeSourceId'," + quotedArgument(sourceId) + ","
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
