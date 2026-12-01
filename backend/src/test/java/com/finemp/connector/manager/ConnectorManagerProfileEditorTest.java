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
        var change = new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(newSource, templateSource, secret));

        assertThat(change.propertiesContent())
                .contains("profiles=finemp,p222222222222")
                .contains("profile.p222222222222.source-id=" + newSource)
                .contains("profile.p222222222222.jdbc-url-env=FINEMP_CONNECTOR_JDBC_URL")
                .contains("profile.p222222222222.identity-code-column=CODIGOEMPRESA")
                .doesNotContain(secret);
        assertThat(change.tokenReference())
                .isEqualTo("FINEMP_CONNECTOR_PROFILE_2222222222222222_TOKEN");
        assertThat(change.connectorCredential()).isEqualTo(secret);
    }

    @Test
    void shouldRejectSourceAlreadyConfigured() throws Exception {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var config = directory.resolve("connector.properties");
        Files.writeString(config, """
                version=1
                profiles=finemp
                profile.finemp.source-id=11111111-1111-1111-1111-111111111111
                """);

        assertThatThrownBy(() -> new ConnectorManagerProfileEditor().prepare(
                config,
                new ConnectorManagerAddProfileRequest(
                        source,
                        UUID.fromString("22222222-2222-2222-2222-222222222222"),
                        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")))
                .isInstanceOf(IllegalArgumentException.class);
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
}
