package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerLogSummaryReaderTest {

    @TempDir Path directory;

    @Test
    void readsOnlyKnownMarkersFromTheNewestRuntimeLog() throws Exception {
        Files.writeString(directory.resolve("connector-20261201.log"), """
                [2026-12-01T09:00:00] runtime-failed
                """);
        Path latest = Files.writeString(directory.resolve("connector-20261202.log"), """
                [2026-12-02T10:00:00] runtime-start
                token=synthetic-private
                jdbc:firebirdsql://private-host/private.fdb
                arbitrary connector output
                [2026-12-02T10:30:00] runtime-exit code=3
                """);

        var summary = new ConnectorManagerLogSummaryReader(directory).read();

        assertThat(summary.available()).isTrue();
        assertThat(summary.state()).isEqualTo(ConnectorManagerLogSummary.State.EXITED);
        assertThat(summary.observedAt()).isEqualTo("2026-12-02T10:30:00");
        assertThat(summary.exitCode()).isEqualTo(3);
        assertThat(summary.logFileName()).isEqualTo(latest.getFileName().toString());
        assertThat(summary.displayText())
                .isEqualTo("Runtime encerrou com código 3 em 02/12/2026 10:30:00");
        assertThat(summary.toString()).doesNotContain(
                "synthetic-private",
                "private-host",
                "private.fdb",
                directory.toString());
    }

    @Test
    void recognizesNewUtf8MarkerAfterLegacyBytesWhenSeparatedByANewlineBoundary() throws Exception {
        byte[] legacy = new byte[] {
                '[', 0, 'o', 0, 'l', 0, 'd', 0, ']', 0, '\r', 0, '\n', 0
        };
        byte[] boundaryAndMarker = "\n[2026-12-02T10:30:00] runtime-start\n"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] content = new byte[legacy.length + boundaryAndMarker.length];
        System.arraycopy(legacy, 0, content, 0, legacy.length);
        System.arraycopy(boundaryAndMarker, 0, content, legacy.length, boundaryAndMarker.length);
        Files.write(directory.resolve("connector-20261202.log"), content);

        var summary = new ConnectorManagerLogSummaryReader(directory).read();

        assertThat(summary.available()).isTrue();
        assertThat(summary.state()).isEqualTo(ConnectorManagerLogSummary.State.STARTED);
        assertThat(summary.observedAt()).isEqualTo("2026-12-02T10:30:00");
    }

    @Test
    void recognizesWrapperFailureAndIgnoresUnexpectedOrMisleadingLines() throws Exception {
        Files.writeString(directory.resolve("connector-20261202.log"), """
                runtime-failed
                [2026-12-02T10:00:00] runtime-start token=private
                [2026-12-02T10:01:00] runtime-failed
                [2026-12-02T10:02:00] runtime-exit code=not-a-number
                """);

        var summary = new ConnectorManagerLogSummaryReader(directory).read();

        assertThat(summary.available()).isTrue();
        assertThat(summary.state()).isEqualTo(ConnectorManagerLogSummary.State.RUNTIME_FAILED);
        assertThat(summary.observedAt()).isEqualTo("2026-12-02T10:01:00");
        assertThat(summary.exitCode()).isNull();
    }

    @Test
    void boundsTheTailReadAndNeverReturnsArbitraryLogContent() throws Exception {
        String privatePrefix = "private-secret-value\n".repeat(10_000);
        Files.writeString(
                directory.resolve("connector-20261202.log"),
                privatePrefix + "[2026-12-02T11:00:00] runtime-start\n");

        var summary = new ConnectorManagerLogSummaryReader(directory).read();

        assertThat(summary.available()).isTrue();
        assertThat(summary.state()).isEqualTo(ConnectorManagerLogSummary.State.STARTED);
        assertThat(summary.observedAt()).isEqualTo("2026-12-02T11:00:00");
        assertThat(summary.toString()).doesNotContain("private-secret-value");
    }

    @Test
    void neverTreatsMarkerShapedTextFromATruncatedPrivateLineAsARuntimeMarker() throws Exception {
        String markerLike = "[2026-12-02T10:30:00] runtime-failed\n";
        String fromBracket = markerLike
                + "x".repeat(ConnectorManagerLogSummaryReader.MAX_TAIL_BYTES - markerLike.length());
        Files.writeString(
                directory.resolve("connector-20261202.log"),
                "private=" + fromBracket);

        var summary = new ConnectorManagerLogSummaryReader(directory).read();

        assertThat(summary.available()).isFalse();
    }

    @Test
    void ignoresFilesOutsideTheRuntimeLogNamingContract() throws Exception {
        Files.writeString(directory.resolve("private.log"), "[2026-12-02T12:00:00] runtime-failed\n");
        Files.writeString(directory.resolve("connector-current.log"), "[2026-12-02T12:01:00] runtime-failed\n");

        assertThat(new ConnectorManagerLogSummaryReader(directory).read().available()).isFalse();
    }
}
