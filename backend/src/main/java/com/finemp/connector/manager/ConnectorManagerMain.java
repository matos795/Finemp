package com.finemp.connector.manager;

import java.awt.GraphicsEnvironment;
import java.io.File;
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
        Path distributionRoot = resolveDistributionRoot(
                System.getProperty("java.class.path"),
                Path.of(System.getProperty("user.dir", ".")));
        if (distributionRoot == null) {
            error.println("FINEMP Connector Manager: não foi possível localizar a distribuição local.");
            return 2;
        }

        Path managerDistributionRoot = distributionRoot;
        SwingUtilities.invokeLater(() -> {
            var frame = new ConnectorManagerFrame(
                    ConnectorManagerService.system(runtimeRoot, powershell, managerDistributionRoot));
            frame.setVisible(true);
        });
        return 0;
    }

    static Path resolveDistributionRoot(String classPath, Path workingDirectory) {
        if (workingDirectory == null) {
            return null;
        }

        Path normalizedWorkingDirectory = workingDirectory.toAbsolutePath().normalize();
        if (classPath != null && !classPath.isBlank()) {
            String[] entries = classPath.split(java.util.regex.Pattern.quote(File.pathSeparator));
            if (entries.length == 1 && !entries[0].isBlank()) {
                try {
                    Path executable = Path.of(entries[0]);
                    if (!executable.isAbsolute()) {
                        executable = normalizedWorkingDirectory.resolve(executable);
                    }
                    executable = executable.toAbsolutePath().normalize();

                    if (Files.isRegularFile(executable)) {
                        Path parent = executable.getParent();
                        if (parent != null) {
                            return parent;
                        }
                    }
                } catch (RuntimeException invalidPath) {
                    // Fall through to an exploded distribution rooted at user.dir.
                }
            }
        }

        Path installer = normalizedWorkingDirectory
                .resolve("windows")
                .resolve("connector-windows-install.ps1");
        return Files.isRegularFile(installer) ? normalizedWorkingDirectory : null;
    }
}
