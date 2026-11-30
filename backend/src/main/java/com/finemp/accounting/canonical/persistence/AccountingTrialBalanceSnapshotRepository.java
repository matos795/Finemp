package com.finemp.accounting.canonical.persistence;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingTrialBalanceSnapshotRepository
        extends JpaRepository<AccountingTrialBalanceSnapshot, UUID> {

    Optional<AccountingTrialBalanceSnapshot>
            findByAccountingSourceIdAndPeriodStartAndPeriodEnd(
                    UUID accountingSourceId,
                    LocalDate periodStart,
                    LocalDate periodEnd);
}
