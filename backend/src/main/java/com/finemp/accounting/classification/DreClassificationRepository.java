package com.finemp.accounting.classification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface DreClassificationRepository
        extends JpaRepository<DreClassification, UUID> {

    Optional<DreClassification> findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO dre_classifications (
                id,
                dre_classification,
                dre_open_classification,
                ebitda_classification
            ) VALUES (
                :id,
                :dre,
                :dreOpen,
                :ebitda
            )
            ON CONFLICT (
                dre_classification,
                dre_open_classification,
                ebitda_classification
            ) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("dre") String dre,
            @Param("dreOpen") String dreOpen,
            @Param("ebitda") String ebitda);
}