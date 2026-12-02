package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerLogViewerTest {

    @TempDir
    Path temp;

    @Test
    void listsOnlyRegularLogFilesNewestFirst() throws Exception {
        Path oldLog = temp.resolve("connector-20261201.log");
        Path newLog = temp.resolve("connector-20261202.log");
        Files.writeString(oldLog, "old");
        Files.writeString(newLog, "new");
        Files.writeString(temp.resolve("notes.txt"), "ignore");
        Files.setLastModifiedTime(oldLog, FileTime.from(Instant.parse("2026-12-01T10:00:00Z")));
        Files.setLastModifiedTime(newLog, FileTime.from(Instant.parse("2026-12-02T10:00:00Z")));

        var logs = new ConnectorManagerLogViewer().read(temp);

        assertThat(logs).extracting(ConnectorManagerLogViewer.LogFile::name)
                .containsExactly("connector-20261202.log", "connector-20261201.log");
        assertThat(logs.getFirst().content()).isEqualTo("new");
    }

    @Test
    void readsOnlyTheTailOfLargeLogs() throws Exception {
        String prefix = "x".repeat(ConnectorManagerLogViewer.MAX_BYTES + 1024);
        Files.writeString(temp.resolve("connector-20261202.log"), prefix + "TAIL");

        var log = new ConnectorManagerLogViewer().read(temp).getFirst();

        assertThat(log.content())
                .startsWith("… início omitido; exibindo o final do log …\n")
                .endsWith("TAIL");
        String payload = log.content().substring(log.content().indexOf('\n') + 1);
        assertThat(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(ConnectorManagerLogViewer.MAX_BYTES);
    }

    @Test
    void ignoresSymlinksAndFilesOutsideTheValidatedDirectory() throws Exception {
        Path outside = Files.createTempFile("finemp-outside-", ".log");
        Files.writeString(outside, "outside");
        Path link = temp.resolve("connector-link.log");

        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException unavailable) {
            return;
        }

        assertThat(new ConnectorManagerLogViewer().read(temp)).isEmpty();
    }

    @Test
    void missingDirectoryReturnsNoLogs() {
        assertThat(new ConnectorManagerLogViewer().read(temp.resolve("missing"))).isEmpty();
    }
}
