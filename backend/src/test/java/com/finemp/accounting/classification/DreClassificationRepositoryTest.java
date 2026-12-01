package com.finemp.accounting.classification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
class DreClassificationRepositoryTest {

    @Autowired
    private DreClassificationRepository repository;

    @Test
    void insertIfAbsentShouldMakeConcurrentStyleReplayIdempotent() {
        int first = repository.insertIfAbsent(
                UUID.randomUUID(),
                "RESULTADO",
                "RECEITAS",
                "SERVICOS");
        int replay = repository.insertIfAbsent(
                UUID.randomUUID(),
                "RESULTADO",
                "RECEITAS",
                "SERVICOS");

        assertThat(first).isEqualTo(1);
        assertThat(replay).isZero();
        assertThat(repository
                .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        "RESULTADO",
                        "RECEITAS",
                        "SERVICOS"))
                .isPresent();
    }
}
