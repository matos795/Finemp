package com.finemp.connector.manager;

import java.awt.GraphicsEnvironment;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
        try {
            var codeSource = ConnectorManagerMain.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                Path location = Path.of(codeSource.getLocation().toURI()).toAbsolutePath().normalize();
                if (Files.isRegularFile(location)) {
                    Path parent = location.getParent();
                    if (parent != null) {
                        return parent;
                    }
                }
                return location;
            }
        } catch (Exception ignored) {
            // Fall back to the process working directory; the service still
            // refuses installation unless the official windows distribution exists.
        }
        return Path.of(".").toAbsolutePath().normalize();
    }
}
