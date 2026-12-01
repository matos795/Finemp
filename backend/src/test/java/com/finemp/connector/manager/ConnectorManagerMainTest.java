package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerMainTest {
    @TempDir Path directory;
    @Test
    void helpUsesTheStandaloneManagerEntryPointWithoutStartingTheGui() {
        var stdout = new ByteArrayOutputStream();
        var stderr = new ByteArrayOutputStream();

        int code = ConnectorManagerMain.execute(
                new String[] {"--help"},
                new PrintStream(stdout),
                new PrintStream(stderr));

        assertThat(code).isZero();
        assertThat(stdout.toString()).contains("FINEMP Connector Manager");
        assertThat(stderr.toString()).isEmpty();
    }

    @Test
    void distributionRootComesFromTheOuterExecutableJarInsteadOfNestedCodeSource() throws Exception {
        Path jar = Files.writeString(directory.resolve("finemp connector-manager.jar"), "synthetic");

        assertThat(ConnectorManagerMain.resolveDistributionRoot(jar.toString(), directory))
                .isEqualTo(directory.toAbsolutePath().normalize());
    }

    @Test
    void explodedDistributionFallsBackToWorkingDirectoryOnlyWhenInstallerExists() throws Exception {
        Path windows = Files.createDirectories(directory.resolve("windows"));
        Files.writeString(windows.resolve("connector-windows-install.ps1"), "# synthetic");

        assertThat(ConnectorManagerMain.resolveDistributionRoot("classes:test-classes", directory))
                .isEqualTo(directory.toAbsolutePath().normalize());
    }

    @Test
    void unsupportedArgumentsFailEarlyWithAConstantDiagnostic() {
        var stdout = new ByteArrayOutputStream();
        var stderr = new ByteArrayOutputStream();

        int code = ConnectorManagerMain.execute(
                new String[] {"--run"},
                new PrintStream(stdout),
                new PrintStream(stderr));

        assertThat(code).isEqualTo(2);
        assertThat(stderr.toString()).contains("argumentos inválidos");
        assertThat(stdout.toString()).isEmpty();
    }
}
