package com.finemp.accounting.movement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface AccountingMovementRepository
        extends JpaRepository<AccountingMovement, UUID> {

    @Query("""
            select movement from AccountingMovement movement join fetch movement.account account
            where movement.accountingSourceId = :sourceId and movement.sourceEntryKey in :entryKeys
            """)
    List<AccountingMovement> findAllForPublication(
            @Param("sourceId") UUID sourceId, @Param("entryKeys") java.util.Collection<String> entryKeys);

    @Query("""
            select movement
            from AccountingMovement movement
            join fetch movement.account account
            join account.accountingSource source
            where source.company.id = :companyId
              and movement.accountingDate between :startDate and :endDate
            order by movement.accountingDate asc
            """)
    List<AccountingMovement> findAllByCompanyAndPeriod(
            @Param("companyId") UUID companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("""
            select case when count(movement) > 0 then true else false end
            from AccountingMovement movement
            join movement.account account
            where account.accountingSource.id = :accountingSourceId
            and movement.sourceEntryKey = :sourceEntryKey
            and movement.side = :side
            """)
    boolean existsBySourceEntryKeyAndSide(
            @Param("accountingSourceId") UUID accountingSourceId,
            @Param("sourceEntryKey") String sourceEntryKey,
            @Param("side") AccountingMovementSide side
    );

    /** Página determinística por Company/período, com filtros opcionais de fonte e conta (#444). */
    @Query(value = """
            select movement
            from AccountingMovement movement
            join fetch movement.account account
            join account.accountingSource source
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and movement.accountingDate between :startDate and :endDate
              and (:allSources = true or source.id = :sourceId)
              and (:allAccounts = true or account.id = :accountId)
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            order by movement.accountingDate asc, source.id asc, movement.sourceEntryKey asc,
                     movement.side asc, movement.id asc
            """,
            countQuery = """
            select count(movement)
            from AccountingMovement movement
            join movement.account account
            join account.accountingSource source
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and movement.accountingDate between :startDate and :endDate
              and (:allSources = true or source.id = :sourceId)
              and (:allAccounts = true or account.id = :accountId)
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            """)
    org.springframework.data.domain.Page<AccountingMovement> searchByCompanyAndPeriod(
            @Param("companyId") UUID companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("allSources") boolean allSources,
            @Param("sourceId") UUID sourceId,
            @Param("allAccounts") boolean allAccounts,
            @Param("accountId") UUID accountId,
            @Param("allBatchCodes") boolean allBatchCodes,
            @Param("batchCode") String batchCode,
            @Param("allDocumentNumbers") boolean allDocumentNumbers,
            @Param("documentNumber") String documentNumber,
            @Param("allOriginCodes") boolean allOriginCodes,
            @Param("originCode") String originCode,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Composição hierárquica do Balancete: a consulta oficial soma contas analíticas
     * descendentes em contas sintéticas pela classificação do CHART. A página e os
     * totais repetem exatamente esse escopo, sempre dentro da mesma Company/fonte.
     */
    default org.springframework.data.domain.Page<AccountingMovement> searchByCompanySourceAndClassificationHierarchy(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate,
            UUID sourceId,
            String classificationPrefix,
            org.springframework.data.domain.Pageable pageable) {
        return searchByCompanySourceAndClassificationHierarchy(
                companyId,
                startDate,
                endDate,
                sourceId,
                classificationPrefix,
                true,
                "",
                true,
                "",
                true,
                "",
                pageable);
    }

    @Query(value = """
            select movement
            from AccountingMovement movement
            join fetch movement.account account
            join account.accountingSource source
            join com.finemp.accounting.canonical.persistence.AccountingAccountSourceAttributes attributes
              on attributes.accountingSourceId = source.id
             and attributes.sourceAccountId = account.externalAccountId
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and source.id = :sourceId
              and movement.accountingDate between :startDate and :endDate
              and (attributes.classificationCode = :classificationPrefix
                   or attributes.classificationCode like concat(:classificationPrefix, '.%'))
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            order by movement.accountingDate asc, source.id asc, movement.sourceEntryKey asc,
                     movement.side asc, movement.id asc
            """,
            countQuery = """
            select count(movement)
            from AccountingMovement movement
            join movement.account account
            join account.accountingSource source
            join com.finemp.accounting.canonical.persistence.AccountingAccountSourceAttributes attributes
              on attributes.accountingSourceId = source.id
             and attributes.sourceAccountId = account.externalAccountId
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and source.id = :sourceId
              and movement.accountingDate between :startDate and :endDate
              and (attributes.classificationCode = :classificationPrefix
                   or attributes.classificationCode like concat(:classificationPrefix, '.%'))
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            """)
    org.springframework.data.domain.Page<AccountingMovement> searchByCompanySourceAndClassificationHierarchy(
            @Param("companyId") UUID companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("sourceId") UUID sourceId,
            @Param("classificationPrefix") String classificationPrefix,
            @Param("allBatchCodes") boolean allBatchCodes,
            @Param("batchCode") String batchCode,
            @Param("allDocumentNumbers") boolean allDocumentNumbers,
            @Param("documentNumber") String documentNumber,
            @Param("allOriginCodes") boolean allOriginCodes,
            @Param("originCode") String originCode,
            org.springframework.data.domain.Pageable pageable);

    default AccountingMovementTotals totalsByCompanySourceAndClassificationHierarchy(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate,
            UUID sourceId,
            String classificationPrefix) {
        return totalsByCompanySourceAndClassificationHierarchy(
                companyId,
                startDate,
                endDate,
                sourceId,
                classificationPrefix,
                true,
                "",
                true,
                "",
                true,
                "");
    }

    @Query("""
            select new com.finemp.accounting.movement.AccountingMovementTotals(
                coalesce(sum(case when movement.side = com.finemp.accounting.movement.AccountingMovementSide.DEBIT
                                  then movement.amount else 0 end), 0),
                coalesce(sum(case when movement.side = com.finemp.accounting.movement.AccountingMovementSide.CREDIT
                                  then movement.amount else 0 end), 0))
            from AccountingMovement movement
            join movement.account account
            join account.accountingSource source
            join com.finemp.accounting.canonical.persistence.AccountingAccountSourceAttributes attributes
              on attributes.accountingSourceId = source.id
             and attributes.sourceAccountId = account.externalAccountId
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and source.id = :sourceId
              and movement.accountingDate between :startDate and :endDate
              and (attributes.classificationCode = :classificationPrefix
                   or attributes.classificationCode like concat(:classificationPrefix, '.%'))
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            """)
    AccountingMovementTotals totalsByCompanySourceAndClassificationHierarchy(
            @Param("companyId") UUID companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("sourceId") UUID sourceId,
            @Param("classificationPrefix") String classificationPrefix,
            @Param("allBatchCodes") boolean allBatchCodes,
            @Param("batchCode") String batchCode,
            @Param("allDocumentNumbers") boolean allDocumentNumbers,
            @Param("documentNumber") String documentNumber,
            @Param("allOriginCodes") boolean allOriginCodes,
            @Param("originCode") String originCode);

    /** Somas exatas de débito e crédito sobre o mesmo filtro, sem página. */
    @Query("""
            select new com.finemp.accounting.movement.AccountingMovementTotals(
                coalesce(sum(case when movement.side = com.finemp.accounting.movement.AccountingMovementSide.DEBIT
                                  then movement.amount else 0 end), 0),
                coalesce(sum(case when movement.side = com.finemp.accounting.movement.AccountingMovementSide.CREDIT
                                  then movement.amount else 0 end), 0))
            from AccountingMovement movement
            join movement.account account
            join account.accountingSource source
            left join com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata metadata
              on metadata.accountingSourceId = source.id
             and metadata.sourceEntryKey = movement.sourceEntryKey
            where source.company.id = :companyId
              and movement.accountingDate between :startDate and :endDate
              and (:allSources = true or source.id = :sourceId)
              and (:allAccounts = true or account.id = :accountId)
              and (:allBatchCodes = true or metadata.batchCode = :batchCode)
              and (:allDocumentNumbers = true or metadata.documentNumber = :documentNumber)
              and (:allOriginCodes = true or metadata.originCode = :originCode)
            """)
    AccountingMovementTotals totalsByCompanyAndPeriod(
            @Param("companyId") UUID companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("allSources") boolean allSources,
            @Param("sourceId") UUID sourceId,
            @Param("allAccounts") boolean allAccounts,
            @Param("accountId") UUID accountId,
            @Param("allBatchCodes") boolean allBatchCodes,
            @Param("batchCode") String batchCode,
            @Param("allDocumentNumbers") boolean allDocumentNumbers,
            @Param("documentNumber") String documentNumber,
            @Param("allOriginCodes") boolean allOriginCodes,
            @Param("originCode") String originCode);
}
