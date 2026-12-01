package com.finemp.connector.manager;

import java.nio.file.Path;
import java.util.List;

interface ConnectorManagerCredentialUpdater {

    ConnectorManagerProcessInvoker.Result update(
            ConnectorManagerCredentialTarget target,
            String connectorCredential);

    static ConnectorManagerCredentialUpdater unavailable() {
        return (target, connectorCredential) ->
                new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerCredentialUpdater system(
            Path powershellExecutable,
            Path updateScript,
            Path runtimeRoot,
            ConnectorManagerSecretStager secretStager,
            ConnectorManagerProcessInvoker elevatedInvoker) {
        if (powershellExecutable == null
                || updateScript == null
                || runtimeRoot == null
                || secretStager == null
                || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid credential updater configuration.");
        }

        String powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        String script = updateScript.toAbsolutePath().normalize().toString();
        String root = runtimeRoot.toAbsolutePath().normalize().toString();

        return (target, connectorCredential) -> {
            if (target == null
                    || connectorCredential == null
                    || !connectorCredential.matches("[A-Za-z0-9_-]{43}")) {
                return new ConnectorManagerProcessInvoker.Result(3, "", "");
            }

            ConnectorManagerSecretStager.StagedSecret staged = null;
            try {
                var stagedResult = secretStager.stage(
                        target.credentialReference(),
                        connectorCredential);
                if (stagedResult.isEmpty()) {
                    return new ConnectorManagerProcessInvoker.Result(3, "", "");
                }
                staged = stagedResult.orElseThrow();

                String command = elevatedCommand(
                        powershell,
                        script,
                        root,
                        staged.path(),
                        target.credentialReference(),
                        target.configSha256());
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
            } finally {
                if (staged != null) {
                    staged.close();
                }
            }
        };
    }

    private static String elevatedCommand(
            String powershell,
            String script,
            String runtimeRoot,
            Path stagedSecret,
            String secretName,
            String configSha256) {
        return "$childArgs=@("
                + "'-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(script) + ","
                + "'-StagedSecretPath'," + quotedArgument(stagedSecret.toString()) + ","
                + "'-SecretName'," + quotedArgument(secretName) + ","
                + "'-ExpectedConfigSha256'," + quotedArgument(configSha256) + ","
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
