package com.finemp.accounting.v2read;

import com.finemp.accounting.canonical.persistence.AccountingTrialBalanceRow;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface AccountingTrialBalanceReadRepository extends Repository<AccountingTrialBalanceRow, UUID> {

    @Query(value = """
            select new com.finemp.accounting.v2read.AccountingTrialBalanceReadRow(
                row.sourceAccountId,
                account.id,
                attributes.classificationCode,
                account.description,
                attributes.accountType,
                row.openingBalance,
                row.debitTotal,
                row.creditTotal,
                row.movement,
                row.closingBalance)
            from AccountingTrialBalanceRow row
            join AccountingAccount account
              on account.accountingSource.id = row.accountingSourceId
             and account.externalAccountId = row.sourceAccountId
            join AccountingAccountSourceAttributes attributes
              on attributes.accountingSourceId = row.accountingSourceId
             and attributes.sourceAccountId = row.sourceAccountId
            where row.snapshot.id = :snapshotId
            order by attributes.classificationCode asc, row.sourceAccountId asc
            """,
            countQuery = """
            select count(row)
            from AccountingTrialBalanceRow row
            where row.snapshot.id = :snapshotId
            """)
    Page<AccountingTrialBalanceReadRow> findBySnapshotId(
            @Param("snapshotId") UUID snapshotId,
            Pageable pageable);
}
