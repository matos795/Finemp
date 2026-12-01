package com.finemp.connector.manager;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;

public final class ConnectorManagerMain {
    private ConnectorManagerMain() {}

    public static void main(String[] args) {
        int code = execute(args, System.out, System.err);
        if (code != 0) {
            System.exit(code);
        }
    }

    static int execute(String[] args, PrintStream output, PrintStream error) {
        if (args != null && args.length == 1 && "--help".equals(args[0])) {
            output.println("FINEMP Connector Manager: execute sem argumentos no Windows para abrir a interface local.");
            return 0;
        }

        if (args != null && args.length == 1 && "--validate-distribution".equals(args[0])) {
            Path root = distributionRoot();
            if (ConnectorManagerService.distributionFilesPresent(root)) {
                output.println("FINEMP Connector Manager: distribuição local válida.");
                return 0;
            }
            error.println("FINEMP Connector Manager: distribuição local incompleta.");
            return 3;
        }

        if (args == null || args.length != 0) {
            error.println("FINEMP Connector Manager: argumentos inválidos. Use --help.");
            return 2;
        }

        if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("windows")) {
            error.println("FINEMP Connector Manager: a interface local exige Windows.");
            return 2;
        }

        if (GraphicsEnvironment.isHeadless()) {
            error.println("FINEMP Connector Manager: ambiente gráfico indisponível.");
            return 2;
        }

        String programData = System.getenv("ProgramData");
        String systemRoot = System.getenv("SystemRoot");
        if (programData == null || programData.isBlank() || systemRoot == null || systemRoot.isBlank()) {
            error.println("FINEMP Connector Manager: diretórios do Windows indisponíveis.");
            return 2;
        }

        Path runtimeRoot = Path.of(programData, "FINEMP", "Connector");
        Path powershell = Path.of(
                systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        Path distributionRoot = distributionRoot();
        SwingUtilities.invokeLater(() -> {
            var frame = new ConnectorManagerFrame(
                    ConnectorManagerService.system(runtimeRoot, powershell, distributionRoot));
            frame.setVisible(true);
        });
        return 0;
    }

    static Path distributionRoot() {
        Path fromClassPath = distributionRootFromClassPath(System.getProperty("java.class.path"));
        if (fromClassPath != null) {
            return fromClassPath;
        }

        try {
            var codeSource = ConnectorManagerMain.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                Path fromLocation = distributionRootFromLocation(codeSource.getLocation().toExternalForm());
                if (fromLocation != null) {
                    return fromLocation;
                }
            }
        } catch (Exception ignored) {
            // Fall through to the working directory. Installation still fails
            // closed unless the official windows distribution is found there.
        }
        return Path.of(".").toAbsolutePath().normalize();
    }

    static Path distributionRootFromClassPath(String classPath) {
        if (classPath == null || classPath.isBlank()) {
            return null;
        }
        String[] entries = classPath.split(Pattern.quote(File.pathSeparator));
        if (entries.length != 1) {
            return null;
        }
        try {
            Path jar = Path.of(entries[0]).toAbsolutePath().normalize();
            if (!Files.isRegularFile(jar)
                    || !jar.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
                return null;
            }
            return jar.getParent();
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    static Path distributionRootFromLocation(String externalLocation) {
        if (externalLocation == null || externalLocation.isBlank()) {
            return null;
        }
        try {
            if (externalLocation.startsWith("file:")) {
                Path location = Path.of(URI.create(externalLocation)).toAbsolutePath().normalize();
                return Files.isRegularFile(location) ? location.getParent() : location;
            }

            int nested = externalLocation.indexOf("nested:");
            if (nested >= 0) {
                String nestedLocation = externalLocation.substring(nested + "nested:".length());
                int entry = nestedLocation.indexOf("/!");
                if (entry < 0) {
                    return null;
                }
                String outerJar = nestedLocation.substring(0, entry);
                Path jar = Path.of(URI.create("file:" + outerJar)).toAbsolutePath().normalize();
                return jar.getParent();
            }
        } catch (RuntimeException invalid) {
            return null;
        }
        return null;
    }
}
