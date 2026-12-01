package com.finemp.connector.manager;

import java.nio.file.Path;
import java.util.List;

interface ConnectorManagerUpdater {

    ConnectorManagerProcessInvoker.Result update(ConnectorManagerUpdateRequest request);

    static ConnectorManagerUpdater unavailable() {
        return request -> new ConnectorManagerProcessInvoker.Result(3, "", "");
    }

    static ConnectorManagerUpdater system(
            Path powershellExecutable,
            Path updateScript,
            Path runtimeRoot,
            ConnectorManagerProcessInvoker elevatedInvoker) {
        if (powershellExecutable == null || updateScript == null || runtimeRoot == null || elevatedInvoker == null) {
            throw new IllegalArgumentException("Invalid elevated updater configuration.");
        }

        var powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        var script = updateScript.toAbsolutePath().normalize().toString();
        var root = runtimeRoot.toAbsolutePath().normalize().toString();

        return request -> elevatedInvoker.invoke(List.of(
                powershell,
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-Command",
                elevatedCommand(powershell, script, root, request.connectorJarPath().toString())));
    }

    private static String elevatedCommand(String powershell, String script, String runtimeRoot, String jar) {
        return "$childArgs=@("
                + "'-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',"
                + quotedArgument(script) + ","
                + "'-ConnectorJarPath'," + quotedArgument(jar) + ","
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
