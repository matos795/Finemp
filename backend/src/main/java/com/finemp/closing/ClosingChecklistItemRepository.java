package com.finemp.closing;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClosingChecklistItemRepository
        extends JpaRepository<ClosingChecklistItem, UUID> {

    List<ClosingChecklistItem> findAllByCompanyIdAndCompetenceMonthOrderByCreatedAtAscIdAsc(
            UUID companyId,
            LocalDate competenceMonth);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select item
            from ClosingChecklistItem item
            where item.id = :id
              and item.company.id = :companyId
            """)
    Optional<ClosingChecklistItem> findLockedByIdAndCompanyId(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId);
}
