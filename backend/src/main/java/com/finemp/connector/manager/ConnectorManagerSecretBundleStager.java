package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

interface ConnectorManagerSecretBundleStager {

    Optional<StagedSecretBundle> stage(Map<String, String> secrets);

    static ConnectorManagerSecretBundleStager unavailable() {
        return secrets -> Optional.empty();
    }

    static ConnectorManagerSecretBundleStager system(
            Path powershellExecutable,
            Path stagingScript,
            ConnectorManagerProcessInvoker invoker) {
        if (powershellExecutable == null || stagingScript == null || invoker == null) {
            throw new IllegalArgumentException("Invalid Connector secret bundle stager configuration.");
        }

        String powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        String script = stagingScript.toAbsolutePath().normalize().toString();

        return secrets -> {
            if (secrets == null || secrets.isEmpty() || secrets.size() > 8) {
                return Optional.empty();
            }

            var safeEnvironment = new LinkedHashMap<String, String>();
            for (var entry : secrets.entrySet()) {
                if (entry.getKey() == null
                        || !entry.getKey().matches("FINEMP_CONNECTOR_[A-Z0-9_]{1,100}")
                        || entry.getValue() == null
                        || entry.getValue().isBlank()
                        || entry.getValue().length() > 4096
                        || entry.getValue().chars().anyMatch(character -> character < 32 || character == 127)) {
                    return Optional.empty();
                }
                safeEnvironment.put(entry.getKey(), entry.getValue());
            }

            Path sealed = null;
            try {
                sealed = Files.createTempFile("finemp-connector-profile-bundle-", ".clixml")
                        .toAbsolutePath()
                        .normalize();

                String names = String.join(",", safeEnvironment.keySet());
                var result = invoker.invoke(
                        List.of(
                                powershell,
                                "-NoProfile",
                                "-NonInteractive",
                                "-ExecutionPolicy", "Bypass",
                                "-File", script,
                                "-SecretNamesCsv", names,
                                "-OutputPath", sealed.toString()),
                        Map.copyOf(safeEnvironment));

                if (result.exitCode() != 0) {
                    Files.deleteIfExists(sealed);
                    return Optional.empty();
                }

                return Optional.of(new StagedSecretBundle(sealed));
            } catch (IOException unavailable) {
                if (sealed != null) {
                    try {
                        Files.deleteIfExists(sealed);
                    } catch (IOException ignored) {
                        // Successful staging is DPAPI protected; cleanup is best effort.
                    }
                }
                return Optional.empty();
            } finally {
                safeEnvironment.replaceAll((name, value) -> "");
                safeEnvironment.clear();
            }
        };
    }

    record StagedSecretBundle(Path path) implements AutoCloseable {
        public StagedSecretBundle {
            if (path == null) {
                throw new IllegalArgumentException("Staged secret bundle path is required.");
            }
            path = path.toAbsolutePath().normalize();
        }

        @Override
        public void close() {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Best effort; content is DPAPI protected and ACL restricted.
            }
        }

        @Override
        public String toString() {
            return "StagedSecretBundle[path=redacted]";
        }
    }
}
