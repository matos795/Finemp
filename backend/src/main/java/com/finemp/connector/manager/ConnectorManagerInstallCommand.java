package com.finemp.connector.manager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

final class ConnectorManagerInstallCommand {
    private ConnectorManagerInstallCommand() {}

    static List<String> elevated(
            String powershellExecutable,
            Path installer,
            Path javaExe,
            Path connectorJar,
            Path config,
            Path runtimeRoot) {
        Objects.requireNonNull(powershellExecutable, "powershellExecutable");
        Objects.requireNonNull(installer, "installer");
        Objects.requireNonNull(javaExe, "javaExe");
        Objects.requireNonNull(connectorJar, "connectorJar");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(runtimeRoot, "runtimeRoot");

        String script = """
                $ErrorActionPreference = 'Stop'
                $powershell = %s
                $arguments = @(
                    '-NoProfile',
                    '-ExecutionPolicy', 'Bypass',
                    '-File', %s,
                    '-JavaExePath', %s,
                    '-ConnectorJarPath', %s,
                    '-ConfigPath', %s,
                    '-RuntimeRoot', %s
                )
                $process = Start-Process -FilePath $powershell -ArgumentList $arguments -Verb RunAs -Wait -PassThru
                exit $process.ExitCode
                """.formatted(
                        literal(powershellExecutable),
                        quotedArgument(installer),
                        quotedArgument(javaExe),
                        quotedArgument(connectorJar),
                        quotedArgument(config),
                        quotedArgument(runtimeRoot));

        String encoded = Base64.getEncoder().encodeToString(
                script.getBytes(StandardCharsets.UTF_16LE));

        return List.of(
                powershellExecutable,
                "-NoProfile",
                "-NonInteractive",
                "-EncodedCommand",
                encoded);
    }

    static String decodeForTest(List<String> command) {
        int index = command.indexOf("-EncodedCommand");
        if (index < 0 || index + 1 >= command.size()) {
            return "";
        }
        return new String(
                Base64.getDecoder().decode(command.get(index + 1)),
                StandardCharsets.UTF_16LE);
    }

    private static String quotedArgument(Path path) {
        // Start-Process ultimately builds a Windows command line. Embed quotes in
        // each path argument so spaces remain one argument in the elevated process.
        return literal("\"" + path.toString() + "\"");
    }

    private static String literal(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
