package com.finemp.success;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClosingDecisionRepository extends JpaRepository<ClosingDecision, UUID> {

    List<ClosingDecision> findAllByCompanyIdOrderByDecisionOnDescIdDesc(UUID companyId);

    Optional<ClosingDecision> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select decision
            from ClosingDecision decision
            where decision.id = :id
              and decision.company.id = :companyId
            """)
    Optional<ClosingDecision> findLockedByIdAndCompanyId(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId);
}
