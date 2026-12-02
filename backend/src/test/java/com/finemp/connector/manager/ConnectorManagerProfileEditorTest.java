package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerProfileEditorTest {

    @TempDir
    java.nio.file.Path directory;

    @Test
    void shouldCloneConnectionAndKeepCredentialOutOfProperties() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                poll-seconds=5
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                profile.finemp.identity-establishment-column=CODIGOESTAB
                profile.finemp.identity-establishment-value=1
                profile.finemp.max-records=25000
                profile.finemp.read-seconds=120
                profile.finemp.query-seconds=30
                profile.finemp.http-seconds=20
                """);

        var secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        var request = new ConnectorManagerAddProfileRequest(newSource, templateSource, secret);
        var change = new ConnectorManagerProfileEditor().prepare(config, request);

        assertThat(change.propertiesContent())
                .contains("profiles=finemp,p222222222222")
                .contains("profile.p222222222222.source-id=" + newSource)
                .contains("profile.p222222222222.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL")
                .contains("profile.p222222222222.identity-code-column=CODIGOEMPRESA")
                .doesNotContain(secret);
        assertThat(change.tokenReference())
                .isEqualTo("FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN");
        assertThat(change.connectorCredential()).isEqualTo(secret);
        assertThat(request.toString())
                .contains("redacted", newSource.toString(), templateSource.toString())
                .doesNotContain(secret);
        assertThat(change.toString())
                .contains("redacted", change.tokenReference())
                .doesNotContain(secret, change.propertiesContent());
    }

    @Test
    void shouldAcceptUtf8BomConfiguration() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, "\uFEFFversion=1\nprofiles=finemp\nprofile.finemp.source-id=" + templateSource + "\n"
                + "profile.finemp.origin=https://app.finemp.com.br\n"
                + "profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN\n"
                + "profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL\n"
                + "profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER\n"
                + "profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD\n"
                + "profile.finemp.identity-table=ESTAB\n"
                + "profile.finemp.identity-code-column=CODIGOEMPRESA\n"
                + "profile.finemp.identity-cnpj-column=CNPJ\n");

        var change = new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(change.propertiesContent()).contains("version=1");
        assertThat(change.propertiesContent().charAt(0)).isNotEqualTo('\uFEFF');
    }

    @Test
    void shouldPreserveEscapedPropertyValuesInAConfigTheRuntimeCanReload() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(
                config,
                "version=1\n"
                        + "profiles=finemp\n"
                        + "profile.finemp.source-id=\\n" + templateSource + "\n"
                        + "profile.finemp.origin=https://app.finemp.com.br\n"
                        + "profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN\n"
                        + "profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL\n"
                        + "profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER\n"
                        + "profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD\n"
                        + "profile.finemp.identity-table=ESTAB\n"
                        + "profile.finemp.identity-code-column=CODIGOEMPRESA\n"
                        + "profile.finemp.identity-cnpj-column=CNPJ\n");

        var change = new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));
        var candidate = directory.resolve("candidate.properties");
        Files.writeString(candidate, change.propertiesContent());

        assertThat(change.propertiesContent())
                .contains("profile.finemp.source-id=\\n" + templateSource)
                .doesNotContain("profile.finemp.source-id=\n" + templateSource);
        var parsed = com.finemp.connector.agent.ConnectorLocalConfiguration.load(candidate);
        assertThat(parsed.profiles()).extracting(com.finemp.connector.agent.ConnectorLocalConfiguration.Profile::sourceId)
                .containsExactly(templateSource, newSource);
    }

    @Test
    void shouldRejectCandidateThatWouldExceedRuntimeConfigurationLimit() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");

        String beforePadding = """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB""";
        String afterPadding = """
                
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                """;
        int baseBytes = (beforePadding + afterPadding)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        String original = beforePadding
                + " ".repeat(32768 - baseBytes - 32)
                + afterPadding;
        Files.writeString(config, original);

        assertThat(Files.size(config)).isLessThanOrEqualTo(32768);
        assertThat(com.finemp.connector.agent.ConnectorLocalConfiguration.load(config)
                .profiles()).hasSize(1);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("size limit");
    }

    @Test
    void shouldRejectNinthProfile() throws Exception {
        var config = directory.resolve("connector.properties");
        var content = new StringBuilder("version=1\nprofiles=");
        for (int i = 1; i <= 8; i++) {
            if (i > 1) content.append(',');
            content.append("p").append(i);
        }
        content.append('\n');
        for (int i = 1; i <= 8; i++) {
            content.append("profile.p").append(i).append(".source-id=00000000-0000-0000-0000-00000000000").append(i).append('\n');
        }
        Files.writeString(config, content.toString());

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        UUID.fromString("99999999-9999-9999-9999-999999999999"),
                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");
    }

    @Test
    void shouldRejectSourceAlreadyConfiguredWithWhitespace() throws Exception {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var template = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(
                config,
                "version=1\n"
                        + "profiles=existing,template\n"
                        + "profile.existing.source-id=" + source + "   \n"
                        + "profile.template.source-id=" + template + "\n");

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        source,
                        template,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already configured");
    }

    @Test
    void shouldUseTemplateSourceWithWhitespace() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(
                config,
                "version=1\n"
                        + "profiles=finemp\n"
                        + "profile.finemp.source-id=" + templateSource + "   \n"
                        + "profile.finemp.origin=https://app.finemp.com.br\n"
                        + "profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN\n"
                        + "profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL\n"
                        + "profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER\n"
                        + "profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD\n"
                        + "profile.finemp.identity-table=ESTAB\n"
                        + "profile.finemp.identity-code-column=CODIGOEMPRESA\n"
                        + "profile.finemp.identity-cnpj-column=CNPJ\n");

        var change = new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(change.propertiesContent())
                .contains("profile.p222222222222.source-id=" + newSource)
                .contains("profile.p222222222222.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL");
    }

    @Test
    void shouldRejectSourceAlreadyConfigured() throws Exception {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var template = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, """
                version=1
                profiles=existing,template
                profile.existing.source-id=11111111-1111-1111-1111-111111111111
                profile.template.source-id=22222222-2222-2222-2222-222222222222
                """);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        source,
                        template,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already configured");
    }

    @Test
    void shouldRejectGeneratedTokenReferenceAlreadyUsedByAnotherCredential() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                """);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("secret reference");
    }

    @Test
    void shouldRejectGeneratedTokenReferenceAlreadyUsedByJdbc() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                """);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        newSource,
                        templateSource,
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("secret reference");
    }

    @Test
    void shouldRejectUnknownTemplateWithoutChangingFile() throws Exception {
        var config = directory.resolve("connector.properties");
        String original = """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                """;
        Files.writeString(config, original);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        UUID.fromString("33333333-3333-3333-3333-333333333333"),
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.readString(config)).isEqualTo(original);
    }

    @Test
    void shouldCreateDedicatedFirebirdReferencesWithoutPersistingConnectionSecrets() throws Exception {
        var templateSource = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var newSource = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var config = directory.resolve("connector-dedicated.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                profile.finemp.identity-establishment-column=CODIGOESTAB
                profile.finemp.identity-establishment-value=1
                profile.finemp.max-records=25000
                profile.finemp.read-seconds=120
                profile.finemp.query-seconds=30
                profile.finemp.http-seconds=20
                """);

        String token = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        String jdbcUrl = "jdbc:firebirdsql://localhost:3050/synthetic.fdb";
        String jdbcUser = "synthetic-user";
        String jdbcPassword = "synthetic-password";

        var change = new ConnectorManagerProfileEditor().prepareNewConnection(
                config,
                new ConnectorManagerAddConnectionProfileRequest(
                        newSource,
                        templateSource,
                        token,
                        jdbcUrl,
                        jdbcUser,
                        jdbcPassword));

        assertThat(change.sourceId()).isEqualTo(newSource);
        assertThat(change.secrets()).hasSize(4);
        assertThat(change.secrets().values()).containsExactlyInAnyOrder(
                token,
                jdbcUrl,
                jdbcUser,
                jdbcPassword);

        assertThat(change.propertiesContent())
                .contains(
                        "profile.p222222222222.source-id=" + newSource,
                        "profile.p222222222222.origin=https\\://app.finemp.com.br",
                        "profile.p222222222222.credential-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN",
                        "profile.p222222222222.jdbc-url-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_JDBC_URL",
                        "profile.p222222222222.jdbc-user-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_JDBC_USER",
                        "profile.p222222222222.jdbc-password-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_JDBC_PASSWORD",
                        "profile.p222222222222.identity-table=ESTAB",
                        "profile.p222222222222.identity-code-column=CODIGOEMPRESA",
                        "profile.p222222222222.identity-cnpj-column=CNPJ")
                .doesNotContain(
                        token,
                        jdbcUrl,
                        jdbcUser,
                        jdbcPassword);

        assertThat(change.toString())
                .contains("secrets=redacted")
                .doesNotContain(token, jdbcUrl, jdbcUser, jdbcPassword);
    }

    @Test
    void shouldRejectDedicatedConnectionSecretReferenceCollision() throws Exception {
        var config = directory.resolve("connector-dedicated-collision.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_PROFILE_2222222222222222_JDBC_PASSWORD
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                """);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepareNewConnection(
                config,
                new ConnectorManagerAddConnectionProfileRequest(
                        UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        UUID.fromString("11111111-1111-1111-1111-111111111111"),
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                        "jdbc:firebirdsql://localhost:3050/synthetic.fdb",
                        "synthetic-user",
                        "synthetic-password")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("secret reference");
    }


    @Test
    void shouldAllowSecretValuesThatCoincideWithOrdinaryConfigurationText() throws Exception {
        var config = directory.resolve("connector-coincidental-text.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                profile.finemp.origin=https://app.finemp.com.br
                profile.finemp.credential-env=FINEMP_CONNECTOR_TOKEN
                profile.finemp.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL
                profile.finemp.jdbc-user-env=FINEMP_CONNECTOR_JDBC_USER
                profile.finemp.jdbc-password-env=FINEMP_CONNECTOR_JDBC_PASSWORD
                profile.finemp.identity-table=ESTAB
                profile.finemp.identity-code-column=CODIGOEMPRESA
                profile.finemp.identity-cnpj-column=CNPJ
                """);

        assertThatCode(() -> new ConnectorManagerProfileEditor().prepareNewConnection(
                config,
                new ConnectorManagerAddConnectionProfileRequest(
                        UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        UUID.fromString("11111111-1111-1111-1111-111111111111"),
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                        "jdbc:firebirdsql://localhost:3050/synthetic.fdb",
                        "profile",
                        "11111111")))
                .doesNotThrowAnyException();
    }

}
