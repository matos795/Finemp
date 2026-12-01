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

    @Test
    void distributionRootUsesTheExecutableJarEvenWhenWorkingDirectoryIsDifferent() throws Exception {
        var distribution = directory.resolve("FINEMP distribution");
        Files.createDirectories(distribution);
        var managerJar = distribution.resolve("finemp-api-0.0.1-SNAPSHOT-connector-manager.jar");
        Files.writeString(managerJar, "synthetic");

        assertThat(ConnectorManagerMain.distributionRootFromClassPath(managerJar.toString()))
                .isEqualTo(distribution.toAbsolutePath().normalize());
    }

    @Test
    void distributionRootUnderstandsSpringBootNestedCodeSourceLocation() throws Exception {
        var distribution = directory.resolve("FINEMP distribution");
        Files.createDirectories(distribution);
        var managerJar = distribution.resolve("finemp-api-0.0.1-SNAPSHOT-connector-manager.jar");
        Files.writeString(managerJar, "synthetic");
        String nestedLocation = "nested:" + managerJar.toUri().getPath() + "/!BOOT-INF/classes/";

        assertThat(ConnectorManagerMain.distributionRootFromLocation(nestedLocation))
                .isEqualTo(distribution.toAbsolutePath().normalize());
    }
}
