package com.finemp.connector.manager;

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
            ConnectorManagerProcessInvoker invoker) {
        if (powershellExecutable == null || installerScript == null || invoker == null) {
            throw new IllegalArgumentException("Invalid elevated installer configuration.");
        }

        var powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        var script = installerScript.toAbsolutePath().normalize().toString();

        return request -> {
            String command = elevatedCommand(powershell, script, request);
            return invoker.invoke(List.of(
                    powershell,
                    "-NoProfile",
                    "-NonInteractive",
                    "-ExecutionPolicy", "Bypass",
                    "-Command", command));
        };
    }

    private static String elevatedCommand(
            String powershell,
            String installerScript,
            ConnectorManagerInstallRequest request) {
        return "$childArgs=@("
                + "'-NoProfile','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(installerScript) + ","
                + "'-JavaExePath'," + quotedArgument(request.javaExePath().toString()) + ","
                + "'-ConnectorJarPath'," + quotedArgument(request.connectorJarPath().toString()) + ","
                + "'-ConfigPath'," + quotedArgument(request.configPath().toString())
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
