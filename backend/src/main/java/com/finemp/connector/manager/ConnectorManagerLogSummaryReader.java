package com.finemp.connector.manager;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.regex.Pattern;

final class ConnectorManagerLogSummaryReader {
    static final int MAX_TAIL_BYTES = 64 * 1024;

    private static final Pattern LOG_NAME = Pattern.compile("connector-\\d{8}\\.log");
    private static final Pattern START = Pattern.compile(
            "^\\[(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})] runtime-start$");
    private static final Pattern EXIT = Pattern.compile(
            "^\\[(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})] runtime-exit code=(-?\\d{1,10})$");
    private static final Pattern FAILED = Pattern.compile(
            "^\\[(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})] runtime-failed$");

    private final Path logDirectory;

    ConnectorManagerLogSummaryReader(Path logDirectory) {
        if (logDirectory == null) {
            throw new IllegalArgumentException("Log directory is required.");
        }
        this.logDirectory = logDirectory.toAbsolutePath().normalize();
    }

    ConnectorManagerLogSummary read() {
        if (Files.isSymbolicLink(logDirectory) || !Files.isDirectory(logDirectory)) {
            return ConnectorManagerLogSummary.unavailable();
        }

        try (var files = Files.list(logDirectory)) {
            var newest = files
                    .filter(path -> LOG_NAME.matcher(path.getFileName().toString()).matches())
                    .filter(path -> !Files.isSymbolicLink(path))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .max(Comparator.comparing(path -> path.getFileName().toString()));
            if (newest.isEmpty()) {
                return ConnectorManagerLogSummary.unavailable();
            }
            return parse(newest.orElseThrow(), readTail(newest.orElseThrow()));
        } catch (Exception unavailable) {
            return ConnectorManagerLogSummary.unavailable();
        }
    }

    private ConnectorManagerLogSummary parse(Path log, String tail) {
        ConnectorManagerLogSummary last = ConnectorManagerLogSummary.unavailable();
        for (String line : tail.split("\\R")) {
            var start = START.matcher(line);
            if (start.matches()) {
                last = new ConnectorManagerLogSummary(
                        true,
                        ConnectorManagerLogSummary.State.STARTED,
                        start.group(1),
                        null,
                        log.getFileName().toString());
                continue;
            }

            var failed = FAILED.matcher(line);
            if (failed.matches()) {
                last = new ConnectorManagerLogSummary(
                        true,
                        ConnectorManagerLogSummary.State.RUNTIME_FAILED,
                        failed.group(1),
                        null,
                        log.getFileName().toString());
                continue;
            }

            var exit = EXIT.matcher(line);
            if (exit.matches()) {
                try {
                    last = new ConnectorManagerLogSummary(
                            true,
                            ConnectorManagerLogSummary.State.EXITED,
                            exit.group(1),
                            Integer.valueOf(exit.group(2)),
                            log.getFileName().toString());
                } catch (NumberFormatException ignored) {
                    // Exact marker shape with an out-of-range code is still untrusted input.
                }
            }
        }
        return last;
    }

    private String readTail(Path log) throws Exception {
        long size = Files.size(log);
        int bytes = (int) Math.min(size, MAX_TAIL_BYTES);
        if (bytes == 0) {
            return "";
        }

        try (var channel = Files.newByteChannel(log, StandardOpenOption.READ)) {
            channel.position(Math.max(0, size - bytes));
            var buffer = ByteBuffer.allocate(bytes);
            while (buffer.hasRemaining()) {
                int read = channel.read(buffer);
                if (read <= 0) {
                    break;
                }
            }
            buffer.flip();
            return StandardCharsets.UTF_8.decode(buffer).toString();
        }
    }
}
