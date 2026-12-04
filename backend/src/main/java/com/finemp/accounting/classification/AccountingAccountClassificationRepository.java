package com.finemp.accounting.classification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountingAccountClassificationRepository
        extends JpaRepository<AccountingAccountClassification, UUID> {

    Optional<AccountingAccountClassification> findByAccountingAccountId(UUID accountingAccountId);

    List<AccountingAccountClassification> findAllByAccountingAccountIdIn(Collection<UUID> accountingAccountIds);

    List<AccountingAccountClassification> findAllByClassificationId(UUID classificationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select classification
            from AccountingAccountClassification classification
            join fetch classification.accountingAccount
            where classification.accountingAccount.id in :accountIds
            """)
    List<AccountingAccountClassification> findAllLockedByAccountingAccountIdIn(
            @Param("accountIds") Collection<UUID> accountIds);
}