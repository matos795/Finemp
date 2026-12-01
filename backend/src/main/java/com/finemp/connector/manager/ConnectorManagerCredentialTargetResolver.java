package com.finemp.connector.manager;

import com.finemp.connector.agent.ConnectorLocalConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

final class ConnectorManagerCredentialTargetResolver {

    ConnectorManagerCredentialTarget resolve(Path configPath, UUID sourceId) {
        if (configPath == null || sourceId == null || !Files.isRegularFile(configPath)) {
            throw new IllegalArgumentException("Connector configuration is unavailable.");
        }

        try {
            var configuration = ConnectorLocalConfiguration.load(configPath);
            var profile = configuration.profiles().stream()
                    .filter(item -> sourceId.equals(item.sourceId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Connector source is not configured."));
            return new ConnectorManagerCredentialTarget(
                    sourceId,
                    profile.credentialEnv(),
                    sha256(Files.readAllBytes(configPath)));
        } catch (IOException unavailable) {
            throw new IllegalArgumentException("Connector configuration is unavailable.", unavailable);
        }
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable.", unavailable);
        }
    }
}
