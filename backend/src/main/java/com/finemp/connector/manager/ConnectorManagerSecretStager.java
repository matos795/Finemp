package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

interface ConnectorManagerSecretStager {

    Optional<StagedSecret> stage(String secretReference, String secret);

    static ConnectorManagerSecretStager unavailable() {
        return (secretReference, secret) -> Optional.empty();
    }

    static ConnectorManagerSecretStager system(
            Path powershellExecutable,
            Path stagingScript,
            ConnectorManagerProcessInvoker invoker) {
        if (powershellExecutable == null || stagingScript == null || invoker == null) {
            throw new IllegalArgumentException("Invalid Connector secret stager configuration.");
        }

        String powershell = powershellExecutable.toAbsolutePath().normalize().toString();
        String script = stagingScript.toAbsolutePath().normalize().toString();

        return (secretReference, secret) -> {
            if (secretReference == null
                    || !secretReference.matches("FINEMP_CONNECTOR_[A-Z0-9_]{1,100}")
                    || secret == null
                    || !secret.matches("[A-Za-z0-9_-]{43}")) {
                return Optional.empty();
            }

            Path sealed = null;
            try {
                sealed = Files.createTempFile("finemp-connector-profile-", ".clixml")
                        .toAbsolutePath()
                        .normalize();

                var command = List.of(
                        powershell,
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-File", script,
                        "-SecretName", secretReference,
                        "-OutputPath", sealed.toString());

                var result = invoker.invoke(
                        command,
                        Map.of(secretReference, secret));
                if (result.exitCode() != 0) {
                    Files.deleteIfExists(sealed);
                    return Optional.empty();
                }

                return Optional.of(new StagedSecret(sealed));
            } catch (IOException unavailable) {
                if (sealed != null) {
                    try {
                        Files.deleteIfExists(sealed);
                    } catch (IOException ignored) {
                        // Temporary content is DPAPI protected after a successful staging attempt.
                    }
                }
                return Optional.empty();
            }
        };
    }

    record StagedSecret(Path path) implements AutoCloseable {
        public StagedSecret {
            if (path == null) {
                throw new IllegalArgumentException("Staged secret path is required.");
            }
            path = path.toAbsolutePath().normalize();
        }

        @Override
        public void close() {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Best effort; the staged payload is DPAPI protected and ACL restricted.
            }
        }

        @Override
        public String toString() {
            return "StagedSecret[path=redacted]";
        }
    }
}
