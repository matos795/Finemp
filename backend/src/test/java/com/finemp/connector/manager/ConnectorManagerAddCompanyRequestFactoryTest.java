package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConnectorManagerAddCompanyRequestFactoryTest {

    @Test
    void createsRequestAndClearsPasswordCharacters() {
        var source = UUID.fromString("22222222-2222-2222-2222-222222222222");
        var template = UUID.fromString("11111111-1111-1111-1111-111111111111");
        char[] secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toCharArray();

        var request = ConnectorManagerAddCompanyRequestFactory.create(
                "  " + source + "  ",
                template,
                secret);

        assertThat(request.sourceId()).isEqualTo(source);
        assertThat(request.templateSourceId()).isEqualTo(template);
        assertThat(request.connectorCredential()).hasSize(43);
        assertThat(secret).containsOnly('\0');
        assertThat(request.toString()).contains("redacted")
                .doesNotContain(request.connectorCredential());
    }

    @Test
    void clearsPasswordCharactersWhenValidationFails() {
        char[] secret = "short".toCharArray();

        assertThatThrownBy(() -> ConnectorManagerAddCompanyRequestFactory.create(
                "not-a-uuid",
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                secret))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(secret).containsOnly('\0');
    }

    @Test
    void rejectsUsingTheSameSourceAsTemplate() {
        var source = UUID.fromString("11111111-1111-1111-1111-111111111111");
        char[] secret = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toCharArray();

        assertThatThrownBy(() -> ConnectorManagerAddCompanyRequestFactory.create(
                source.toString(),
                source,
                secret))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(secret).containsOnly('\0');
    }
}
