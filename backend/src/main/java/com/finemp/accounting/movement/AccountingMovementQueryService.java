package com.finemp.accounting.movement;

import org.springframework.stereotype.Service;

import com.finemp.accounting.canonical.persistence.AccountingEntrySourceMetadata;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.List;
import java.util.UUID;

@Service
public class AccountingMovementQueryService {

    private final AccountingMovementRepository accountingMovementRepository;
    private final AccountingMovementSourceMetadataRepository sourceMetadataRepository;

    public AccountingMovementQueryService(
            AccountingMovementRepository accountingMovementRepository,
            AccountingMovementSourceMetadataRepository sourceMetadataRepository) {
        this.accountingMovementRepository = accountingMovementRepository;
        this.sourceMetadataRepository = sourceMetadataRepository;
    }

    public List<AccountingMovementResponse> findByCompanyAndPeriod(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate) {
        validatePeriod(startDate, endDate);

        return accountingMovementRepository
                .findAllByCompanyAndPeriod(
                        companyId,
                        startDate,
                        endDate)
                .stream()
                .map(AccountingMovementResponse::from)
                .toList();
    }

    private void validatePeriod(
            LocalDate startDate,
            LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw new InvalidAccountingPeriodException();
        }
    }

    /**
     * Página, contagem e totais vêm de consultas distintas: REPEATABLE_READ garante o mesmo
     * snapshot mesmo se uma publicação for confirmada entre elas.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AccountingMovementSearchResponse search(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate,
            UUID accountingSourceId,
            UUID accountId,
            int page,
            int size) {
        return search(companyId, startDate, endDate, accountingSourceId, accountId, null, null, null, null, page, size);
    }

    public AccountingMovementSearchResponse search(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate,
            UUID accountingSourceId,
            UUID accountId,
            String classificationPrefix,
            int page,
            int size) {
        return search(
                companyId,
                startDate,
                endDate,
                accountingSourceId,
                accountId,
                classificationPrefix,
                null,
                null,
                null,
                page,
                size);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AccountingMovementSearchResponse search(
            UUID companyId,
            LocalDate startDate,
            LocalDate endDate,
            UUID accountingSourceId,
            UUID accountId,
            String classificationPrefix,
            String batchCode,
            String documentNumber,
            String originCode,
            int page,
            int size) {
        validatePeriod(startDate, endDate);
        if (page < 0 || size < 1 || size > 200) {
            throw new IllegalArgumentException("Invalid movements page.");
        }
        var normalizedPrefix = classificationPrefix == null ? null : classificationPrefix.trim();
        if (normalizedPrefix != null && normalizedPrefix.isEmpty()) {
            normalizedPrefix = null;
        }
        if (normalizedPrefix != null && (accountingSourceId == null || accountId != null)) {
            throw new IllegalArgumentException(
                    "Hierarchical movement search requires accountingSourceId and no direct accountId.");
        }
        var metadataFilters = MetadataFilters.of(batchCode, documentNumber, originCode);

        var pageable = org.springframework.data.domain.PageRequest.of(page, size);
        org.springframework.data.domain.Page<AccountingMovement> result;
        AccountingMovementTotals totals;

        if (normalizedPrefix != null) {
            if (metadataFilters.none()) {
                result = accountingMovementRepository.searchByCompanySourceAndClassificationHierarchy(
                        companyId,
                        startDate,
                        endDate,
                        accountingSourceId,
                        normalizedPrefix,
                        pageable);
                totals = accountingMovementRepository.totalsByCompanySourceAndClassificationHierarchy(
                        companyId,
                        startDate,
                        endDate,
                        accountingSourceId,
                        normalizedPrefix);
            } else {
                result = accountingMovementRepository.searchByCompanySourceAndClassificationHierarchy(
                        companyId,
                        startDate,
                        endDate,
                        accountingSourceId,
                        normalizedPrefix,
                        metadataFilters.allBatchCodes(),
                        metadataFilters.batchCode(),
                        metadataFilters.allDocumentNumbers(),
                        metadataFilters.documentNumber(),
                        metadataFilters.allOriginCodes(),
                        metadataFilters.originCode(),
                        pageable);
                totals = accountingMovementRepository.totalsByCompanySourceAndClassificationHierarchy(
                        companyId,
                        startDate,
                        endDate,
                        accountingSourceId,
                        normalizedPrefix,
                        metadataFilters.allBatchCodes(),
                        metadataFilters.batchCode(),
                        metadataFilters.allDocumentNumbers(),
                        metadataFilters.documentNumber(),
                        metadataFilters.allOriginCodes(),
                        metadataFilters.originCode());
            }
        } else {
            UUID none = new UUID(0, 0);
            boolean allSources = accountingSourceId == null;
            boolean allAccounts = accountId == null;
            UUID sourceId = allSources ? none : accountingSourceId;
            UUID account = allAccounts ? none : accountId;

            result = accountingMovementRepository.searchByCompanyAndPeriod(
                    companyId,
                    startDate,
                    endDate,
                    allSources,
                    sourceId,
                    allAccounts,
                    account,
                    metadataFilters.allBatchCodes(),
                    metadataFilters.batchCode(),
                    metadataFilters.allDocumentNumbers(),
                    metadataFilters.documentNumber(),
                    metadataFilters.allOriginCodes(),
                    metadataFilters.originCode(),
                    pageable);
            totals = accountingMovementRepository.totalsByCompanyAndPeriod(
                    companyId,
                    startDate,
                    endDate,
                    allSources,
                    sourceId,
                    allAccounts,
                    account,
                    metadataFilters.allBatchCodes(),
                    metadataFilters.batchCode(),
                    metadataFilters.allDocumentNumbers(),
                    metadataFilters.documentNumber(),
                    metadataFilters.allOriginCodes(),
                    metadataFilters.originCode());
        }

        var metadata = sourceMetadataFor(result.getContent());

        return new AccountingMovementSearchResponse(
                result.getContent().stream()
                        .map(movement -> AccountingMovementSearchResponse.Item.from(movement, metadata.get(
                                new SourceEntry(movement.getAccountingSourceId(), movement.getSourceEntryKey()))))
                        .toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                AccountingMovementSearchResponse.Totals.from(totals),
                AccountingMovementSearchResponse.NOT_SYNCHRONIZED);
    }

    private Map<SourceEntry, AccountingEntrySourceMetadata> sourceMetadataFor(List<AccountingMovement> page) {
        if (page.isEmpty()) {
            return Map.of();
        }
        var sourceIds = page.stream().map(AccountingMovement::getAccountingSourceId).collect(Collectors.toSet());
        var entryKeys = page.stream().map(AccountingMovement::getSourceEntryKey).collect(Collectors.toSet());
        var wanted = page.stream()
                .map(movement -> new SourceEntry(movement.getAccountingSourceId(), movement.getSourceEntryKey()))
                .collect(Collectors.toSet());
        var bySourceEntry = new HashMap<SourceEntry, AccountingEntrySourceMetadata>();
        for (var candidate : sourceMetadataRepository.findCandidates(sourceIds, entryKeys)) {
            var key = new SourceEntry(candidate.getAccountingSourceId(), candidate.getSourceEntryKey());
            if (wanted.contains(key)) {
                bySourceEntry.put(key, candidate);
            }
        }
        return bySourceEntry;
    }

    private record MetadataFilters(
            boolean allBatchCodes,
            String batchCode,
            boolean allDocumentNumbers,
            String documentNumber,
            boolean allOriginCodes,
            String originCode) {

        private boolean none() {
            return allBatchCodes && allDocumentNumbers && allOriginCodes;
        }

        private static MetadataFilters of(String batchCode, String documentNumber, String originCode) {
            String batch = normalize(batchCode);
            String document = normalize(documentNumber);
            String origin = normalize(originCode);
            return new MetadataFilters(
                    batch == null,
                    batch == null ? "" : batch,
                    document == null,
                    document == null ? "" : document,
                    origin == null,
                    origin == null ? "" : origin);
        }

        private static String normalize(String value) {
            if (value == null) {
                return null;
            }
            String normalized = value.trim();
            if (normalized.isEmpty()) {
                return null;
            }
            if (normalized.length() > 255) {
                throw new IllegalArgumentException("Movement metadata filter is too long.");
            }
            return normalized;
        }
    }

    private record SourceEntry(UUID accountingSourceId, String sourceEntryKey) {}
}
