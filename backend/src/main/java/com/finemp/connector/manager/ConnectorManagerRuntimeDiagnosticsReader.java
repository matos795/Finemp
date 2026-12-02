package com.finemp.connector.manager;

import tools.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

final class ConnectorManagerRuntimeDiagnosticsReader {

    private final Path runtimeRoot;
    private final ObjectMapper mapper;

    ConnectorManagerRuntimeDiagnosticsReader(Path runtimeRoot) {
        this(runtimeRoot, new ObjectMapper());
    }

    ConnectorManagerRuntimeDiagnosticsReader(Path runtimeRoot, ObjectMapper mapper) {
        if (runtimeRoot == null || mapper == null) {
            throw new IllegalArgumentException("Runtime diagnostics configuration is required.");
        }
        this.runtimeRoot = runtimeRoot.toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    ConnectorManagerRuntimeDiagnostics read() {
        Path runtimeConfig = runtimeRoot.resolve("connector-windows-runtime.json");
        if (!Files.isRegularFile(runtimeConfig)) {
            return ConnectorManagerRuntimeDiagnostics.unavailable();
        }

        try {
            var root = mapper.readTree(Files.readString(runtimeConfig));
            if (root.path("version").asInt(-1) != 1) {
                return ConnectorManagerRuntimeDiagnostics.unavailable();
            }

            Path java = absolutePath(root.path("javaExePath").asText(null));
            Path jar = absolutePath(root.path("connectorJarPath").asText(null));
            Path logs = absolutePath(root.path("logDirectory").asText(null));

            if (java == null
                    || jar == null
                    || logs == null
                    || !Files.isRegularFile(java)
                    || !Files.isRegularFile(jar)
                    || !Files.isDirectory(logs)
                    || !insideRuntimeRoot(jar)
                    || !insideRuntimeRoot(logs)) {
                return ConnectorManagerRuntimeDiagnostics.unavailable();
            }

            return new ConnectorManagerRuntimeDiagnostics(
                    true,
                    java,
                    jar,
                    logs,
                    sha256(jar),
                    new ConnectorManagerLogSummaryReader(logs).read());
        } catch (Exception unavailable) {
            return ConnectorManagerRuntimeDiagnostics.unavailable();
        }
    }

    private Path absolutePath(String value) {
        if (value == null || value.isBlank() || value.indexOf('\0') >= 0) {
            return null;
        }
        try {
            Path path = Path.of(value);
            if (!path.isAbsolute()) {
                return null;
            }
            return path.toAbsolutePath().normalize();
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private boolean insideRuntimeRoot(Path path) throws Exception {
        Path realRoot = runtimeRoot.toRealPath();
        Path realPath = path.toRealPath();
        return realPath.startsWith(realRoot);
    }

    private String sha256(Path path) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[8192];
            for (int read; (read = input.read(buffer)) >= 0; ) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
