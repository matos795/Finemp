package com.finemp.connector.manager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

final class ConnectorManagerProfileEditor {
    static final String TOKEN_PREFIX = "FINEMP_CONNECTOR_PROFILE_";

    ProfileChange prepare(Path configPath, ConnectorManagerAddProfileRequest request) {
        if (configPath == null || request == null) {
            throw new IllegalArgumentException("Config and request are required.");
        }
        try {
            var values = new Properties();
            String raw = Files.readString(configPath, StandardCharsets.UTF_8);
            if (!raw.isEmpty() && raw.charAt(0) == '\uFEFF') {
                raw = raw.substring(1);
            }
            try (var reader = new java.io.StringReader(raw)) {
                values.load(reader);
            }

            String template = findProfileBySource(values, request.templateSourceId());
            if (template == null) {
                throw new IllegalArgumentException("Template profile not found.");
            }
            if (findProfileBySource(values, request.sourceId()) != null) {
                throw new IllegalArgumentException("Source already configured.");
            }

            String profile = profileName(request.sourceId());
            var profileNames = parseProfiles(values.getProperty("profiles"));
            if (profileNames.containsKey(profile)) {
                throw new IllegalArgumentException("Generated profile name already exists.");
            }
            if (profileNames.size() >= 8) {
                throw new IllegalArgumentException("Connector profile limit reached.");
            }

            String templatePrefix = "profile." + template + ".";
            String targetPrefix = "profile." + profile + ".";
            var next = new LinkedHashMap<String, String>();
            for (String name : values.stringPropertyNames()) {
                next.put(name, values.getProperty(name));
            }

            next.put(targetPrefix + "source-id", request.sourceId().toString());
            for (String field : new String[]{
                    "origin",
                    "jdbc-url-env",
                    "jdbc-user-env",
                    "jdbc-password-env",
                    "identity-table",
                    "identity-code-column",
                    "identity-cnpj-column",
                    "identity-establishment-column",
                    "identity-establishment-value",
                    "max-records",
                    "read-seconds",
                    "query-seconds",
                    "http-seconds"}) {
                String value = values.getProperty(templatePrefix + field);
                if (value != null && !value.isBlank()) {
                    next.put(targetPrefix + field, value.trim());
                }
            }

            String tokenReference = tokenReference(request.sourceId());
            ensureSecretReferenceAvailable(values, tokenReference);
            next.put(targetPrefix + "credential-env", tokenReference);
            profileNames.put(profile, profile);
            next.put("profiles", String.join(",", profileNames.keySet()));

            String rendered = render(next);
            if (rendered.getBytes(StandardCharsets.UTF_8).length > 32768) {
                throw new IllegalArgumentException("Connector configuration size limit reached.");
            }

            return new ProfileChange(rendered, tokenReference, request.connectorCredential());
        } catch (IOException unreadable) {
            throw new IllegalArgumentException("Connector configuration is unavailable.", unreadable);
        }
    }

    ConnectionProfileChange prepareNewConnection(
            Path configPath,
            ConnectorManagerAddConnectionProfileRequest request) {
        if (configPath == null || request == null) {
            throw new IllegalArgumentException("Config and request are required.");
        }

        try {
            var values = new Properties();
            String raw = Files.readString(configPath, StandardCharsets.UTF_8);
            if (!raw.isEmpty() && raw.charAt(0) == '\uFEFF') {
                raw = raw.substring(1);
            }
            try (var reader = new java.io.StringReader(raw)) {
                values.load(reader);
            }

            String template = findProfileBySource(values, request.templateSourceId());
            if (template == null) {
                throw new IllegalArgumentException("Template profile not found.");
            }
            if (findProfileBySource(values, request.sourceId()) != null) {
                throw new IllegalArgumentException("Source already configured.");
            }

            String profile = profileName(request.sourceId());
            var profileNames = parseProfiles(values.getProperty("profiles"));
            if (profileNames.containsKey(profile)) {
                throw new IllegalArgumentException("Generated profile name already exists.");
            }
            if (profileNames.size() >= 8) {
                throw new IllegalArgumentException("Connector profile limit reached.");
            }

            String templatePrefix = "profile." + template + ".";
            String targetPrefix = "profile." + profile + ".";
            var next = new LinkedHashMap<String, String>();
            for (String name : values.stringPropertyNames()) {
                next.put(name, values.getProperty(name));
            }

            next.put(targetPrefix + "source-id", request.sourceId().toString());
            for (String field : new String[]{
                    "origin",
                    "identity-table",
                    "identity-code-column",
                    "identity-cnpj-column",
                    "identity-establishment-column",
                    "identity-establishment-value",
                    "max-records",
                    "read-seconds",
                    "query-seconds",
                    "http-seconds"}) {
                String value = values.getProperty(templatePrefix + field);
                if (value != null && !value.isBlank()) {
                    next.put(targetPrefix + field, value.trim());
                }
            }

            String referenceBase = TOKEN_PREFIX
                    + request.sourceId().toString().replace("-", "").substring(0, 16).toUpperCase();
            var secrets = new LinkedHashMap<String, String>();
            secrets.put(referenceBase + "_TOKEN", request.connectorCredential());
            secrets.put(referenceBase + "_JDBC_URL", request.jdbcUrl());
            secrets.put(referenceBase + "_JDBC_USER", request.jdbcUser());
            secrets.put(referenceBase + "_JDBC_PASSWORD", request.jdbcPassword());

            for (String reference : secrets.keySet()) {
                ensureSecretReferenceAvailable(values, reference);
            }

            next.put(targetPrefix + "credential-env", referenceBase + "_TOKEN");
            next.put(targetPrefix + "jdbc-url-env", referenceBase + "_JDBC_URL");
            next.put(targetPrefix + "jdbc-user-env", referenceBase + "_JDBC_USER");
            next.put(targetPrefix + "jdbc-password-env", referenceBase + "_JDBC_PASSWORD");
            profileNames.put(profile, profile);
            next.put("profiles", String.join(",", profileNames.keySet()));

            String rendered = render(next);
            if (rendered.getBytes(StandardCharsets.UTF_8).length > 32768) {
                throw new IllegalArgumentException("Connector configuration size limit reached.");
            }

            return new ConnectionProfileChange(
                    rendered,
                    request.sourceId(),
                    secrets);
        } catch (IOException unreadable) {
            throw new IllegalArgumentException("Connector configuration is unavailable.", unreadable);
        }
    }

    private String findProfileBySource(Properties values, UUID sourceId) {
        for (String profile : parseProfiles(values.getProperty("profiles")).keySet()) {
            String configuredSourceId = values.getProperty("profile." + profile + ".source-id");
            if (configuredSourceId != null && sourceId.toString().equals(configuredSourceId.trim())) {
                return profile;
            }
        }
        return null;
    }

    private LinkedHashMap<String, String> parseProfiles(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Connector profiles are missing.");
        }
        var result = new LinkedHashMap<String, String>();
        for (String value : raw.split(",")) {
            String profile = value.trim();
            if (!profile.matches("[a-z][a-z0-9-]{0,31}") || result.put(profile, profile) != null) {
                throw new IllegalArgumentException("Invalid Connector profiles.");
            }
        }
        return result;
    }

    private void ensureSecretReferenceAvailable(Properties values, String candidate) {
        for (String name : values.stringPropertyNames()) {
            if (!name.endsWith("-env")) {
                continue;
            }
            String reference = values.getProperty(name);
            if (reference != null && candidate.equals(reference.trim())) {
                throw new IllegalArgumentException("Generated Connector secret reference already exists.");
            }
        }
    }

    private static String profileName(UUID sourceId) {
        return "p" + sourceId.toString().replace("-", "").substring(0, 12);
    }

    private String tokenReference(UUID sourceId) {
        return TOKEN_PREFIX + sourceId.toString().replace("-", "").substring(0, 16).toUpperCase() + "_TOKEN";
    }

    private String render(LinkedHashMap<String, String> values) {
        var out = new StringBuilder();
        values.forEach((key, value) -> out
                .append(escapeProperty(key, true))
                .append('=')
                .append(escapeProperty(value, false))
                .append('\n'));
        return out.toString();
    }

    private String escapeProperty(String value, boolean key) {
        var escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\' -> escaped.append("\\\\");
                case '\t' -> escaped.append("\\t");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\f' -> escaped.append("\\f");
                case '=', ':', '#', '!' -> escaped.append('\\').append(character);
                case ' ' -> {
                    if (key || index == 0) {
                        escaped.append("\\ ");
                    } else {
                        escaped.append(' ');
                    }
                }
                default -> {
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }

    record ConnectionProfileChange(
            String propertiesContent,
            UUID sourceId,
            Map<String, String> secrets) {
        ConnectionProfileChange {
            if (propertiesContent == null || sourceId == null || secrets == null || secrets.size() != 4) {
                throw new IllegalArgumentException("Invalid connection profile change.");
            }
            secrets = Map.copyOf(secrets);
            if (secrets.entrySet().stream().anyMatch(entry ->
                    entry.getKey() == null
                            || !entry.getKey().matches("FINEMP_CONNECTOR_[A-Z0-9_]{1,100}")
                            || entry.getValue() == null
                            || entry.getValue().isBlank())) {
                throw new IllegalArgumentException("Invalid connection profile secrets.");
            }

            var parsed = new Properties();
            try (var reader = new java.io.StringReader(propertiesContent)) {
                parsed.load(reader);
            } catch (IOException invalid) {
                throw new IllegalArgumentException("Invalid connection profile properties.", invalid);
            }

            String prefix = "profile." + profileName(sourceId) + ".";
            var references = java.util.Set.of(
                    requiredReference(parsed, prefix + "credential-env"),
                    requiredReference(parsed, prefix + "jdbc-url-env"),
                    requiredReference(parsed, prefix + "jdbc-user-env"),
                    requiredReference(parsed, prefix + "jdbc-password-env"));
            if (references.size() != 4 || !secrets.keySet().equals(references)) {
                throw new IllegalArgumentException("Connection profile must serialize only generated secret references.");
            }
        }

        private static String requiredReference(Properties properties, String key) {
            String value = properties.getProperty(key);
            if (value == null || !value.matches("FINEMP_CONNECTOR_[A-Z0-9_]{1,100}")) {
                throw new IllegalArgumentException("Missing connection profile secret reference.");
            }
            return value;
        }

        @Override
        public String toString() {
            return "ConnectionProfileChange[sourceId=" + sourceId + ", secrets=redacted]";
        }
    }

    record ProfileChange(String propertiesContent, String tokenReference, String connectorCredential) {
        ProfileChange {
            if (propertiesContent == null || tokenReference == null || connectorCredential == null) {
                throw new IllegalArgumentException("Invalid profile change.");
            }
            if (propertiesContent.contains(connectorCredential)) {
                throw new IllegalArgumentException("Secret must never be written to connector.properties.");
            }
        }

        @Override
        public String toString() {
            return "ProfileChange[tokenReference=" + tokenReference + ", connectorCredential=redacted]";
        }
    }
}
