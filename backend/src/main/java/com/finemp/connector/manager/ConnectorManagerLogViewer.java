package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the protected runtime logs inside the Manager process.
 *
 * <p>Keeping the viewer in-process avoids delegating the protected directory to Explorer,
 * whose desktop shell may run with a different Windows access token.</p>
 */
final class ConnectorManagerLogViewer {

    static final int MAX_BYTES = 128 * 1024;
    private static final int MAX_FILES = 20;

    List<LogFile> read(Path logDirectory) {
        if (logDirectory == null || !Files.isDirectory(logDirectory, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }

        try (var paths = Files.list(logDirectory)) {
            return paths
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(ConnectorManagerLogViewer::isConnectorLog)
                    .sorted(Comparator.comparingLong(ConnectorManagerLogViewer::lastModified)
                            .reversed())
                    .limit(MAX_FILES)
                    .map(this::readFile)
                    .filter(log -> log != null)
                    .toList();
        } catch (IOException unavailable) {
            return List.of();
        }
    }

    private static boolean isConnectorLog(Path path) {
        String name = path.getFileName().toString();
        return name.startsWith("connector-") && name.endsWith(".log");
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis();
        } catch (IOException unavailable) {
            return Long.MIN_VALUE;
        }
    }

    private LogFile readFile(Path path) {
        try {
            long size = Files.size(path);
            int bytesToRead = (int) Math.min(size, MAX_BYTES);
            long start = Math.max(0L, size - bytesToRead);
            var buffer = ByteBuffer.allocate(bytesToRead);

            try (var channel = FileChannel.open(path, StandardOpenOption.READ)) {
                channel.position(start);
                while (buffer.hasRemaining() && channel.read(buffer) > 0) {
                    // Read at most the configured tail window.
                }
            }

            buffer.flip();
            String content = StandardCharsets.UTF_8.decode(buffer).toString();
            if (start > 0) {
                content = "… início omitido; exibindo o final do log …\n" + content;
            }
            return new LogFile(path.getFileName().toString(), content);
        } catch (IOException unavailable) {
            return null;
        }
    }

    record LogFile(String name, String content) {
    }
}
