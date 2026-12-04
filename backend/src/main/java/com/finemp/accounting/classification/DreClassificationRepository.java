package com.finemp.accounting.classification;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface DreClassificationRepository extends JpaRepository<DreClassification, UUID> {

    Optional<DreClassification> findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification);

    List<DreClassification> findAllByActiveOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc(
            boolean active);

    List<DreClassification> findAllByOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc();

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select classification from DreClassification classification where classification.id = :id")
    Optional<DreClassification> findByIdForUpdate(@Param("id") UUID id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select classification from DreClassification classification")
    List<DreClassification> findAllForUpdate();

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select classification from DreClassification classification where classification.id in :ids")
    List<DreClassification> findAllByIdForUpdate(@Param("ids") Collection<UUID> ids);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO dre_classifications (
                id,
                dre_classification,
                dre_open_classification,
                ebitda_classification,
                active,
                system_seed,
                version
            ) VALUES (
                :id,
                :dre,
                :dreOpen,
                :ebitda,
                TRUE,
                FALSE,
                0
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
