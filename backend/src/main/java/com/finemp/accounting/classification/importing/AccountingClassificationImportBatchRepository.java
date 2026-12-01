package com.finemp.accounting.classification.importing;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AccountingClassificationImportBatchRepository
        extends JpaRepository<AccountingClassificationImportBatch, UUID> {

    Page<AccountingClassificationImportBatch> findAllByCompanyId(UUID companyId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select batch
            from AccountingClassificationImportBatch batch
            where batch.id = :batchId
              and batch.companyId = :companyId
            """)
    Optional<AccountingClassificationImportBatch> findLockedByIdAndCompanyId(
            @Param("batchId") UUID batchId,
            @Param("companyId") UUID companyId);
}
