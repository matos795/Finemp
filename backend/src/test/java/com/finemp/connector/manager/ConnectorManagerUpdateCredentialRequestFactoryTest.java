package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConnectorManagerUpdateCredentialRequestFactoryTest {

    @Test
    void createsRequestAndClearsCredentialCharacters() {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        char[] secret = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB".toCharArray();

        var request = ConnectorManagerUpdateCredentialRequestFactory.create(source, secret);

        assertThat(request.sourceId()).isEqualTo(source);
        assertThat(request.connectorCredential()).hasSize(43);
        assertThat(secret).containsOnly('\0');
        assertThat(request.toString())
                .contains("redacted", source.toString())
                .doesNotContain(request.connectorCredential());
    }

    @Test
    void clearsCredentialCharactersWhenValidationFails() {
        char[] secret = "short".toCharArray();

        assertThatThrownBy(() -> ConnectorManagerUpdateCredentialRequestFactory.create(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                secret))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(secret).containsOnly('\0');
    }
}
