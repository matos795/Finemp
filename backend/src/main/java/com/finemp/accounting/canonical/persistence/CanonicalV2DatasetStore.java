package com.finemp.accounting.canonical.persistence;

import com.finemp.accounting.canonical.v2.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CanonicalV2DatasetStore {
    private final AccountingAccountSourceAttributesRepository accountAttributes;
    private final AccountingEntrySourceMetadataRepository entryMetadata;
    private final AccountingDailyDebitCreditTotalsRepository dailyTotals;
    private final AccountingMonthlyDebitCreditTotalsRepository monthlyTotals;
    private final AccountingOriginCatalogEntryRepository originCatalog;
    private final AccountingTrialBalanceSnapshotRepository trialBalanceSnapshots;
    private final AccountingTrialBalanceRowRepository trialBalanceRows;

    public CanonicalV2DatasetStore(
            AccountingAccountSourceAttributesRepository accountAttributes,
            AccountingEntrySourceMetadataRepository entryMetadata,
            AccountingDailyDebitCreditTotalsRepository dailyTotals,
            AccountingMonthlyDebitCreditTotalsRepository monthlyTotals,
            AccountingOriginCatalogEntryRepository originCatalog,
            AccountingTrialBalanceSnapshotRepository trialBalanceSnapshots,
            AccountingTrialBalanceRowRepository trialBalanceRows) {
        this.accountAttributes = accountAttributes;
        this.entryMetadata = entryMetadata;
        this.dailyTotals = dailyTotals;
        this.monthlyTotals = monthlyTotals;
        this.originCatalog = originCatalog;
        this.trialBalanceSnapshots = trialBalanceSnapshots;
        this.trialBalanceRows = trialBalanceRows;
    }

    public AccountingAccountSourceAttributes persistAccountSourceAttributes(
            UUID accountingSourceId,
            CanonicalAccountingAccount account) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(account.codes(), "account.codes");

        var existing = accountAttributes.findByAccountingSourceIdAndSourceAccountId(
                accountingSourceId,
                account.sourceAccountId());
        if (existing.isPresent()) {
            if (!sameAccountAttributes(existing.get(), account)) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        var codes = account.codes();
        return accountAttributes.saveAndFlush(new AccountingAccountSourceAttributes(
                accountingSourceId,
                account.sourceAccountId(),
                account.classificationCode(),
                codes.accountType(),
                codes.calculationType(),
                codes.balanceNature(),
                codes.balanceControl(),
                codes.showInBalanceSheet(),
                codes.nativeDreCode(),
                codes.nativeDreAccount()));
    }

    public AccountingEntrySourceMetadata persistEntrySourceMetadata(
            UUID accountingSourceId,
            CanonicalEntrySourceMetadata metadata) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(metadata, "metadata");

        var existing = entryMetadata.findByAccountingSourceIdAndSourceEntryKey(
                accountingSourceId,
                metadata.sourceEntryKey());
        if (existing.isPresent()) {
            if (!sameEntryMetadata(existing.get(), metadata)) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        return entryMetadata.saveAndFlush(new AccountingEntrySourceMetadata(
                accountingSourceId,
                metadata.sourceEntryKey(),
                normalizeSourceRecordedAt(metadata.sourceRecordedAt()),
                metadata.historyCode(),
                metadata.originCode(),
                metadata.entryTypeCode(),
                metadata.dataOriginCode(),
                metadata.batchCode(),
                metadata.documentNumber(),
                metadata.operationGroupKey(),
                metadata.transactionKey(),
                metadata.originEstablishmentCode()));
    }

    /**
     * Legacy single-row helper kept for focused persistence fixtures.
     * Production SyncRun publication uses replaceDailyTotalsScope so removals are
     * represented and previous source revisions remain auditable.
     */
    public AccountingDailyDebitCreditTotals persistDailyTotals(
            UUID accountingSourceId,
            CanonicalAccountDailyDebitCreditTotals total) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(total, "total");

        var existing = dailyTotals
                .findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndDayAndEntryTypeCodeAndSupersededAtIsNull(
                        accountingSourceId,
                        total.establishmentCode(),
                        total.sourceAccountId(),
                        total.day(),
                        total.entryTypeCode());
        if (existing.isPresent()) {
            if (!sameDailyTotal(existing.get(), total)) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        return dailyTotals.saveAndFlush(new AccountingDailyDebitCreditTotals(
                accountingSourceId,
                total.establishmentCode(),
                total.sourceAccountId(),
                total.day(),
                total.entryTypeCode(),
                total.debitTotal(),
                total.creditTotal()));
    }

    /**
     * Replaces the entire current daily aggregate scope for one SyncRun.
     * Identical content is an idempotent replay and creates no new revision.
     */
    public void replaceDailyTotalsScope(
            UUID accountingSourceId,
            LocalDate startDate,
            LocalDate endDate,
            UUID syncRunId,
            Instant publishedAt,
            List<CanonicalAccountDailyDebitCreditTotals> incoming) {
        requireRevisionContext(accountingSourceId, startDate, endDate, syncRunId, publishedAt, incoming);

        var incomingByKey = new LinkedHashMap<DailyKey, CanonicalAccountDailyDebitCreditTotals>();
        for (var total : incoming) {
            Objects.requireNonNull(total, "daily total");
            if (total.day().isBefore(startDate) || total.day().isAfter(endDate)) {
                throw new CanonicalPersistenceConflictException();
            }
            var key = new DailyKey(
                    total.establishmentCode(),
                    total.sourceAccountId(),
                    total.day(),
                    total.entryTypeCode());
            var previous = incomingByKey.putIfAbsent(key, total);
            if (previous != null && !sameDailyTotal(previous, total)) {
                throw new CanonicalPersistenceConflictException();
            }
        }

        var current = dailyTotals.findAllByAccountingSourceIdAndDayBetweenAndSupersededAtIsNull(
                accountingSourceId,
                startDate,
                endDate);
        if (sameDailyScope(current, incomingByKey)) {
            return;
        }

        for (var stored : current) {
            stored.supersede(syncRunId, publishedAt);
        }
        if (!current.isEmpty()) {
            dailyTotals.saveAllAndFlush(current);
        }

        var revisions = incomingByKey.values().stream()
                .map(total -> new AccountingDailyDebitCreditTotals(
                        accountingSourceId,
                        total.establishmentCode(),
                        total.sourceAccountId(),
                        total.day(),
                        total.entryTypeCode(),
                        total.debitTotal(),
                        total.creditTotal(),
                        syncRunId,
                        publishedAt))
                .toList();
        if (!revisions.isEmpty()) {
            dailyTotals.saveAllAndFlush(revisions);
        }
    }

    /**
     * Legacy single-row helper kept for focused persistence fixtures.
     * Production SyncRun publication uses replaceMonthlyTotalsScope.
     */
    public AccountingMonthlyDebitCreditTotals persistMonthlyTotals(
            UUID accountingSourceId,
            CanonicalAccountMonthlyDebitCreditTotals total) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(total, "total");
        var month = total.month().atDay(1);

        var existing = monthlyTotals
                .findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndMonthAndEntryTypeCodeAndSupersededAtIsNull(
                        accountingSourceId,
                        total.establishmentCode(),
                        total.sourceAccountId(),
                        month,
                        total.entryTypeCode());
        if (existing.isPresent()) {
            if (!sameMonthlyTotal(existing.get(), total)) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        return monthlyTotals.saveAndFlush(new AccountingMonthlyDebitCreditTotals(
                accountingSourceId,
                total.establishmentCode(),
                total.sourceAccountId(),
                month,
                total.entryTypeCode(),
                total.debitTotal(),
                total.creditTotal()));
    }

    /**
     * Replaces all current monthly aggregates whose month_start is in the given
     * complete-month scope.
     */
    public void replaceMonthlyTotalsScope(
            UUID accountingSourceId,
            LocalDate startDate,
            LocalDate endDate,
            UUID syncRunId,
            Instant publishedAt,
            List<CanonicalAccountMonthlyDebitCreditTotals> incoming) {
        requireRevisionContext(accountingSourceId, startDate, endDate, syncRunId, publishedAt, incoming);

        var incomingByKey = new LinkedHashMap<MonthlyKey, CanonicalAccountMonthlyDebitCreditTotals>();
        for (var total : incoming) {
            Objects.requireNonNull(total, "monthly total");
            var month = total.month().atDay(1);
            if (month.isBefore(startDate) || month.isAfter(endDate)) {
                throw new CanonicalPersistenceConflictException();
            }
            var key = new MonthlyKey(
                    total.establishmentCode(),
                    total.sourceAccountId(),
                    month,
                    total.entryTypeCode());
            var previous = incomingByKey.putIfAbsent(key, total);
            if (previous != null && !sameMonthlyTotal(previous, total)) {
                throw new CanonicalPersistenceConflictException();
            }
        }

        var current = monthlyTotals.findAllByAccountingSourceIdAndMonthBetweenAndSupersededAtIsNull(
                accountingSourceId,
                startDate,
                endDate);
        if (sameMonthlyScope(current, incomingByKey)) {
            return;
        }

        for (var stored : current) {
            stored.supersede(syncRunId, publishedAt);
        }
        if (!current.isEmpty()) {
            monthlyTotals.saveAllAndFlush(current);
        }

        var revisions = incomingByKey.values().stream()
                .map(total -> new AccountingMonthlyDebitCreditTotals(
                        accountingSourceId,
                        total.establishmentCode(),
                        total.sourceAccountId(),
                        total.month().atDay(1),
                        total.entryTypeCode(),
                        total.debitTotal(),
                        total.creditTotal(),
                        syncRunId,
                        publishedAt))
                .toList();
        if (!revisions.isEmpty()) {
            monthlyTotals.saveAllAndFlush(revisions);
        }
    }

    public AccountingOriginCatalogEntry persistOriginCatalogEntry(
            UUID accountingSourceId,
            CanonicalOriginCatalogEntry entry) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(entry, "entry");

        var existing = originCatalog.findByAccountingSourceIdAndOriginCode(
                accountingSourceId,
                entry.originCode());
        if (existing.isPresent()) {
            if (!Objects.equals(existing.get().getDescription(), entry.description())) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        return originCatalog.saveAndFlush(new AccountingOriginCatalogEntry(
                accountingSourceId,
                entry.originCode(),
                entry.description()));
    }

    /**
     * Legacy exact-snapshot helper retained for test/setup callers.
     * Production SyncRun publication uses replaceTrialBalanceSnapshot.
     */
    public AccountingTrialBalanceSnapshot persistTrialBalance(
            UUID accountingSourceId,
            CanonicalTrialBalanceSnapshot snapshot) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(snapshot, "snapshot");

        var existing = trialBalanceSnapshots
                .findByAccountingSourceIdAndPeriodStartAndPeriodEndAndSupersededAtIsNull(
                        accountingSourceId,
                        snapshot.startDate(),
                        snapshot.endDate());

        if (existing.isPresent()) {
            var storedRows = trialBalanceRows.findAllBySnapshotIdOrderBySourceAccountIdAsc(existing.get().getId());
            if (!sameTrialBalance(storedRows, snapshot.rows())) {
                throw new CanonicalPersistenceConflictException();
            }
            return existing.get();
        }

        return insertTrialBalance(accountingSourceId, null, null, snapshot);
    }

    /**
     * Publishes a new current revision only when the exact-period source snapshot
     * changes. The superseded snapshot and its rows remain immutable.
     */
    public AccountingTrialBalanceSnapshot replaceTrialBalanceSnapshot(
            UUID accountingSourceId,
            UUID syncRunId,
            Instant publishedAt,
            CanonicalTrialBalanceSnapshot snapshot) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(syncRunId, "syncRunId");
        Objects.requireNonNull(publishedAt, "publishedAt");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(snapshot.startDate(), "snapshot.startDate");
        Objects.requireNonNull(snapshot.endDate(), "snapshot.endDate");
        Objects.requireNonNull(snapshot.rows(), "snapshot.rows");

        var existing = trialBalanceSnapshots
                .findByAccountingSourceIdAndPeriodStartAndPeriodEndAndSupersededAtIsNull(
                        accountingSourceId,
                        snapshot.startDate(),
                        snapshot.endDate());

        if (existing.isPresent()) {
            var storedRows = trialBalanceRows.findAllBySnapshotIdOrderBySourceAccountIdAsc(existing.get().getId());
            if (sameTrialBalance(storedRows, snapshot.rows())) {
                return existing.get();
            }
            existing.get().supersede(syncRunId, publishedAt);
            trialBalanceSnapshots.saveAndFlush(existing.get());
        }

        return insertTrialBalance(accountingSourceId, syncRunId, publishedAt, snapshot);
    }

    private AccountingTrialBalanceSnapshot insertTrialBalance(
            UUID accountingSourceId,
            UUID syncRunId,
            Instant publishedAt,
            CanonicalTrialBalanceSnapshot snapshot) {
        var persisted = trialBalanceSnapshots.saveAndFlush(new AccountingTrialBalanceSnapshot(
                accountingSourceId,
                snapshot.startDate(),
                snapshot.endDate(),
                syncRunId,
                publishedAt));

        var rows = snapshot.rows().stream()
                .map(row -> new AccountingTrialBalanceRow(
                        persisted,
                        accountingSourceId,
                        row.sourceAccountId(),
                        row.openingBalance(),
                        row.debitTotal(),
                        row.creditTotal(),
                        row.movement(),
                        row.closingBalance()))
                .toList();
        if (!rows.isEmpty()) {
            trialBalanceRows.saveAllAndFlush(rows);
        }
        return persisted;
    }

    private boolean sameDailyScope(
            List<AccountingDailyDebitCreditTotals> stored,
            Map<DailyKey, CanonicalAccountDailyDebitCreditTotals> incoming) {
        if (stored.size() != incoming.size()) {
            return false;
        }
        for (var row : stored) {
            var candidate = incoming.get(new DailyKey(
                    row.getEstablishmentCode(),
                    row.getSourceAccountId(),
                    row.getDay(),
                    row.getEntryTypeCode()));
            if (candidate == null || !sameDailyTotal(row, candidate)) {
                return false;
            }
        }
        return true;
    }

    private boolean sameMonthlyScope(
            List<AccountingMonthlyDebitCreditTotals> stored,
            Map<MonthlyKey, CanonicalAccountMonthlyDebitCreditTotals> incoming) {
        if (stored.size() != incoming.size()) {
            return false;
        }
        for (var row : stored) {
            var candidate = incoming.get(new MonthlyKey(
                    row.getEstablishmentCode(),
                    row.getSourceAccountId(),
                    row.getMonth(),
                    row.getEntryTypeCode()));
            if (candidate == null || !sameMonthlyTotal(row, candidate)) {
                return false;
            }
        }
        return true;
    }

    private boolean sameTrialBalance(
            List<AccountingTrialBalanceRow> stored,
            List<CanonicalTrialBalanceRow> incoming) {
        if (stored.size() != incoming.size()) {
            return false;
        }
        var incomingByAccount = new LinkedHashMap<String, CanonicalTrialBalanceRow>();
        for (var row : incoming) {
            if (incomingByAccount.putIfAbsent(row.sourceAccountId(), row) != null) {
                return false;
            }
        }
        for (var row : stored) {
            var candidate = incomingByAccount.get(row.getSourceAccountId());
            if (candidate == null
                    || !sameMoney(row.getOpeningBalance(), candidate.openingBalance())
                    || !sameMoney(row.getDebitTotal(), candidate.debitTotal())
                    || !sameMoney(row.getCreditTotal(), candidate.creditTotal())
                    || !sameMoney(row.getMovement(), candidate.movement())
                    || !sameMoney(row.getClosingBalance(), candidate.closingBalance())) {
                return false;
            }
        }
        return true;
    }

    private void requireRevisionContext(
            UUID accountingSourceId,
            LocalDate startDate,
            LocalDate endDate,
            UUID syncRunId,
            Instant publishedAt,
            List<?> incoming) {
        Objects.requireNonNull(accountingSourceId, "accountingSourceId");
        Objects.requireNonNull(startDate, "startDate");
        Objects.requireNonNull(endDate, "endDate");
        Objects.requireNonNull(syncRunId, "syncRunId");
        Objects.requireNonNull(publishedAt, "publishedAt");
        Objects.requireNonNull(incoming, "incoming");
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Invalid aggregate revision scope.");
        }
    }

    private boolean sameAccountAttributes(
            AccountingAccountSourceAttributes stored,
            CanonicalAccountingAccount incoming) {
        var codes = incoming.codes();
        return Objects.equals(stored.getClassificationCode(), incoming.classificationCode())
                && Objects.equals(stored.getAccountType(), codes.accountType())
                && Objects.equals(stored.getCalculationType(), codes.calculationType())
                && Objects.equals(stored.getBalanceNature(), codes.balanceNature())
                && Objects.equals(stored.getBalanceControl(), codes.balanceControl())
                && Objects.equals(stored.getShowInBalanceSheet(), codes.showInBalanceSheet())
                && Objects.equals(stored.getNativeDreCode(), codes.nativeDreCode())
                && Objects.equals(stored.getNativeDreAccount(), codes.nativeDreAccount());
    }

    private boolean sameEntryMetadata(
            AccountingEntrySourceMetadata stored,
            CanonicalEntrySourceMetadata incoming) {
        return Objects.equals(
                        stored.getSourceRecordedAt(),
                        normalizeSourceRecordedAt(incoming.sourceRecordedAt()))
                && Objects.equals(stored.getHistoryCode(), incoming.historyCode())
                && Objects.equals(stored.getOriginCode(), incoming.originCode())
                && Objects.equals(stored.getEntryTypeCode(), incoming.entryTypeCode())
                && Objects.equals(stored.getDataOriginCode(), incoming.dataOriginCode())
                && Objects.equals(stored.getBatchCode(), incoming.batchCode())
                && Objects.equals(stored.getDocumentNumber(), incoming.documentNumber())
                && Objects.equals(stored.getOperationGroupKey(), incoming.operationGroupKey())
                && Objects.equals(stored.getTransactionKey(), incoming.transactionKey())
                && Objects.equals(stored.getOriginEstablishmentCode(), incoming.originEstablishmentCode());
    }

    private boolean sameDailyTotal(
            CanonicalAccountDailyDebitCreditTotals first,
            CanonicalAccountDailyDebitCreditTotals second) {
        return sameMoney(first.debitTotal(), second.debitTotal())
                && sameMoney(first.creditTotal(), second.creditTotal());
    }

    private boolean sameMonthlyTotal(
            CanonicalAccountMonthlyDebitCreditTotals first,
            CanonicalAccountMonthlyDebitCreditTotals second) {
        return sameMoney(first.debitTotal(), second.debitTotal())
                && sameMoney(first.creditTotal(), second.creditTotal());
    }

    private boolean sameDailyTotal(
            AccountingDailyDebitCreditTotals stored,
            CanonicalAccountDailyDebitCreditTotals incoming) {
        return sameMoney(stored.getDebitTotal(), incoming.debitTotal())
                && sameMoney(stored.getCreditTotal(), incoming.creditTotal());
    }

    private boolean sameMonthlyTotal(
            AccountingMonthlyDebitCreditTotals stored,
            CanonicalAccountMonthlyDebitCreditTotals incoming) {
        return sameMoney(stored.getDebitTotal(), incoming.debitTotal())
                && sameMoney(stored.getCreditTotal(), incoming.creditTotal());
    }

    private Instant normalizeSourceRecordedAt(Instant sourceRecordedAt) {
        return sourceRecordedAt == null ? null : sourceRecordedAt.truncatedTo(ChronoUnit.MICROS);
    }

    private boolean sameMoney(BigDecimal first, BigDecimal second) {
        return first == null ? second == null : second != null && first.compareTo(second) == 0;
    }

    private record DailyKey(
            String establishmentCode,
            String sourceAccountId,
            LocalDate day,
            String entryTypeCode) {
    }

    private record MonthlyKey(
            String establishmentCode,
            String sourceAccountId,
            LocalDate month,
            String entryTypeCode) {
    }
}
