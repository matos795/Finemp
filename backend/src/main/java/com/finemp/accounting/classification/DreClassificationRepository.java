package com.finemp.accounting.classification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DreClassificationRepository
        extends JpaRepository<DreClassification, UUID> {

    Optional<DreClassification> findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification);
}