package com.finemp.accounting.classification;

import com.finemp.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class DreClassificationRepositoryIntegrationTest {

    @Autowired
    private DreClassificationRepository repository;

    @Test
    void shouldPersistGlobalDreClassification() {

        DreClassification classification = repository.save(
                new DreClassification(
                        "EBITDA",
                        "RECEITA BRUTA",
                        "SERVIÇOS"));

        DreClassification persisted = repository.findById(classification.getId())
                .orElseThrow();

        assertThat(persisted.getDreClassification())
                .isEqualTo("EBITDA");

        assertThat(persisted.getDreOpenClassification())
                .isEqualTo("RECEITA BRUTA");

        assertThat(persisted.getEbitdaClassification())
                .isEqualTo("SERVIÇOS");
    }

    @Test
    void shouldRejectDuplicateClassificationCombination() {

        repository.saveAndFlush(
                new DreClassification(
                        "EBITDA",
                        "RECEITA BRUTA",
                        "SERVIÇOS"));

        assertThatThrownBy(() -> repository.saveAndFlush(
                new DreClassification(
                        "EBITDA",
                        "RECEITA BRUTA",
                        "SERVIÇOS")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldInsertGlobalClassificationIdempotentlyOnConflict() {
        int inserted = repository.insertIfAbsent(
                java.util.UUID.randomUUID(),
                "RESULTADO",
                "RECEITAS",
                "SERVICOS");
        int replay = repository.insertIfAbsent(
                java.util.UUID.randomUUID(),
                "RESULTADO",
                "RECEITAS",
                "SERVICOS");

        assertThat(inserted).isEqualTo(1);
        assertThat(replay).isZero();
        assertThat(repository
                .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        "RESULTADO",
                        "RECEITAS",
                        "SERVICOS"))
                .isPresent();
    }

    @Test
    void shouldLoadCanonicalFinempSeedFromFlyway() {
        var revenue = repository
                .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        "EBITDA",
                        "RECEITA BRUTA",
                        "LOCAÇÃO DE BENS MÓVEIS")
                .orElseThrow();

        var financial = repository
                .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        "FINANCEIRAS",
                        "FINANCEIRAS",
                        "(-) DESPESAS FINANCEIRAS")
                .orElseThrow();

        var incomeTax = repository
                .findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        "(-) IR E CS",
                        "(-) IR E CS",
                        "(-) IR E CS")
                .orElseThrow();

        assertThat(revenue.isSystemSeed()).isTrue();
        assertThat(revenue.isActive()).isTrue();
        assertThat(financial.isSystemSeed()).isTrue();
        assertThat(incomeTax.isSystemSeed()).isTrue();
    }

    @Test
    void shouldPreserveSpecialClassificationMarkers() {

        DreClassification classification = repository.save(
                new DreClassification(
                        "0",
                        "(-) Verificar",
                        "N/A"));

        DreClassification persisted = repository.findById(classification.getId())
                .orElseThrow();

        assertThat(persisted.getDreClassification())
                .isEqualTo("0");

        assertThat(persisted.getDreOpenClassification())
                .isEqualTo("(-) Verificar");

        assertThat(persisted.getEbitdaClassification())
                .isEqualTo("N/A");
    }
}