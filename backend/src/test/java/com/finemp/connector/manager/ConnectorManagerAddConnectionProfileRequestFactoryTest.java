package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConnectorManagerAddConnectionProfileRequestFactoryTest {

    @Test
    void createsDedicatedConnectionRequestAndClearsBothSecretCharacterArrays() {
        var source = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var template = UUID.fromString("11111111-1111-1111-1111-111111111111");
        char[] connectorSecret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toCharArray();
        char[] firebirdPassword = "synthetic-password".toCharArray();

        var request = ConnectorManagerAddConnectionProfileRequestFactory.create(
                source.toString(),
                template,
                connectorSecret,
                "jdbc:firebirdsql://localhost:3050/synthetic.fdb",
                "synthetic-user",
                firebirdPassword);

        assertThat(request.sourceId()).isEqualTo(source);
        assertThat(request.templateSourceId()).isEqualTo(template);
        assertThat(request.jdbcUrl()).startsWith("jdbc:firebirdsql:");
        assertThat(request.jdbcUser()).isEqualTo("synthetic-user");
        assertThat(connectorSecret).containsOnly('\0');
        assertThat(firebirdPassword).containsOnly('\0');
        assertThat(request.toString())
                .contains("redacted")
                .doesNotContain(
                        request.connectorCredential(),
                        request.jdbcUrl(),
                        request.jdbcUser(),
                        request.jdbcPassword());
    }

    @Test
    void clearsBothSecretArraysWhenValidationFails() {
        char[] connectorSecret = "short".toCharArray();
        char[] firebirdPassword = "synthetic-password".toCharArray();

        assertThatThrownBy(() -> ConnectorManagerAddConnectionProfileRequestFactory.create(
                "not-a-uuid",
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                connectorSecret,
                "not-jdbc",
                "synthetic-user",
                firebirdPassword))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(connectorSecret).containsOnly('\0');
        assertThat(firebirdPassword).containsOnly('\0');
    }

    @Test
    void rejectsControlCharactersAndNonFirebirdJdbcUrls() {
        char[] connectorSecret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toCharArray();
        char[] firebirdPassword = "synthetic-password".toCharArray();

        assertThatThrownBy(() -> ConnectorManagerAddConnectionProfileRequestFactory.create(
                "22222222-2222-2222-2222-222222222222",
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                connectorSecret,
                "jdbc:postgresql://localhost/synthetic",
                "synthetic-user\nprivate",
                firebirdPassword))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(connectorSecret).containsOnly('\0');
        assertThat(firebirdPassword).containsOnly('\0');
    }

    @Test
    void preservesFirebirdPasswordWhitespaceExactly() {
        char[] connectorSecret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toCharArray();
        char[] firebirdPassword = " synthetic password ".toCharArray();

        var request = ConnectorManagerAddConnectionProfileRequestFactory.create(
                "22222222-2222-2222-2222-222222222222",
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                connectorSecret,
                "  jdbc:firebirdsql://localhost:3050/synthetic.fdb  ",
                "  synthetic-user  ",
                firebirdPassword);

        assertThat(request.jdbcUrl()).isEqualTo("jdbc:firebirdsql://localhost:3050/synthetic.fdb");
        assertThat(request.jdbcUser()).isEqualTo("synthetic-user");
        assertThat(request.jdbcPassword()).isEqualTo(" synthetic password ");
        assertThat(connectorSecret).containsOnly('\0');
        assertThat(firebirdPassword).containsOnly('\0');
    }

}
