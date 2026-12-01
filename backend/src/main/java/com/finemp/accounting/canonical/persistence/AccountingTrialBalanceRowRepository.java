package com.finemp.accounting.canonical.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingTrialBalanceRowRepository
        extends JpaRepository<AccountingTrialBalanceRow, UUID> {

    List<AccountingTrialBalanceRow> findAllBySnapshotIdOrderBySourceAccountIdAsc(UUID snapshotId);
}
