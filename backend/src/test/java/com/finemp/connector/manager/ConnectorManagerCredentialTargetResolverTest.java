package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectorManagerCredentialTargetResolverTest {

    @TempDir Path directory;

    @Test
    void resolvesCredentialReferenceAndFingerprintsTheExactConfiguration() throws Exception {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        var config = directory.resolve("connector.properties");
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

        var target = new ConnectorManagerCredentialTargetResolver().resolve(config, source);

        assertThat(target.sourceId()).isEqualTo(source);
        assertThat(target.credentialReference()).isEqualTo("FINEMP_CONNECTOR_TOKEN");
        assertThat(target.configSha256()).matches("[a-f0-9]{64}");
        assertThat(target.toString())
                .contains(source.toString(), "redacted")
                .doesNotContain("FINEMP_CONNECTOR_TOKEN", target.configSha256());
    }

    @Test
    void rejectsSourceThatIsNotConfigured() throws Exception {
        var config = directory.resolve("connector.properties");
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

        assertThatThrownBy(() -> new ConnectorManagerCredentialTargetResolver().resolve(
                config,
                UUID.fromString("22222222-2222-2222-2222-222222222222")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    void updateRequestNeverPrintsTheCredential() {
        String secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        var request = new ConnectorManagerCredentialUpdateRequest(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                secret);

        assertThat(request.toString()).contains("redacted").doesNotContain(secret);
    }
}
