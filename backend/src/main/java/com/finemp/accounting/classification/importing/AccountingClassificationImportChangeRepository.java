package com.finemp.accounting.classification.importing;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingClassificationImportChangeRepository
        extends JpaRepository<AccountingClassificationImportChange, UUID> {

    List<AccountingClassificationImportChange> findAllByBatchIdOrderById(UUID batchId);
}
