package com.finemp.finance.reporting;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface ManagerialBalanceAdjustmentRepository
        extends JpaRepository<ManagerialBalanceAdjustment, UUID> {

    List<ManagerialBalanceAdjustment> findAllByCompanyIdOrderByDescriptionAscIdAsc(UUID companyId);

    Optional<ManagerialBalanceAdjustment> findByIdAndCompanyId(UUID id, UUID companyId);

    @Query("""
            select adjustment
            from ManagerialBalanceAdjustment adjustment
            where adjustment.company.id = :companyId
              and adjustment.active = true
              and adjustment.validFrom <= :asOf
              and (adjustment.validUntil is null or adjustment.validUntil >= :asOf)
            order by adjustment.group, adjustment.description, adjustment.id
            """)
    List<ManagerialBalanceAdjustment> findActiveAt(
            @Param("companyId") UUID companyId,
            @Param("asOf") LocalDate asOf);
}
