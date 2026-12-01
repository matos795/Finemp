package com.finemp.accounting.canonical.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finemp.TestcontainersConfiguration;
import com.finemp.accounting.account.AccountingAccount;
import com.finemp.accounting.account.AccountingAccountRepository;
import com.finemp.accounting.canonical.v2.CanonicalAccountDailyDebitCreditTotals;
import com.finemp.accounting.canonical.v2.CanonicalAccountMonthlyDebitCreditTotals;
import com.finemp.accounting.canonical.v2.CanonicalAccountingAccount;
import com.finemp.accounting.canonical.v2.CanonicalEntrySourceMetadata;
import com.finemp.accounting.canonical.v2.CanonicalOriginCatalogEntry;
import com.finemp.accounting.canonical.v2.CanonicalTrialBalanceRow;
import com.finemp.accounting.canonical.v2.CanonicalTrialBalanceSnapshot;
import com.finemp.accounting.canonical.v2.SourceAccountCodes;
import com.finemp.accounting.source.AccountingSource;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CanonicalV2DatasetStoreIntegrationTest {

    @Autowired private CanonicalV2DatasetStore store;
    @Autowired private AccountingAccountSourceAttributesRepository accountAttributes;
    @Autowired private AccountingEntrySourceMetadataRepository entryMetadata;
    @Autowired private AccountingDailyDebitCreditTotalsRepository dailyTotals;
    @Autowired private AccountingMonthlyDebitCreditTotalsRepository monthlyTotals;
    @Autowired private AccountingOriginCatalogEntryRepository originCatalog;
    @Autowired private AccountingTrialBalanceSnapshotRepository trialBalanceSnapshots;
    @Autowired private AccountingTrialBalanceRowRepository trialBalanceRows;
    @Autowired private AccountingAccountRepository accounts;
    @Autowired private AccountingSourceRepository sources;
    @Autowired private CompanyRepository companies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void shouldPersistCanonicalV2RowsIdempotentlyWithExactDecimals() {
        var fixture = fixture("A");
        var account = canonicalAccount("100", "1.1.01", "Synthetic revenue");
        var metadata = metadata("entry-1", "ORIG");
        var daily = new CanonicalAccountDailyDebitCreditTotals(
                "1", "100", LocalDate.of(2026, 7, 10), "NORMAL",
                new BigDecimal("10.1000"), new BigDecimal("0.0001"));
        var monthly = new CanonicalAccountMonthlyDebitCreditTotals(
                "1", "100", YearMonth.of(2026, 7), "NORMAL",
                new BigDecimal("100.1000"), new BigDecimal("20.0001"));
        var origin = new CanonicalOriginCatalogEntry("ORIG", "Synthetic origin");

        store.persistAccountSourceAttributes(fixture.source().getId(), account);
        store.persistEntrySourceMetadata(fixture.source().getId(), metadata);
        store.persistDailyTotals(fixture.source().getId(), daily);
        store.persistMonthlyTotals(fixture.source().getId(), monthly);
        store.persistOriginCatalogEntry(fixture.source().getId(), origin);

        store.persistAccountSourceAttributes(fixture.source().getId(), account);
        store.persistEntrySourceMetadata(fixture.source().getId(), metadata);
        store.persistDailyTotals(fixture.source().getId(), daily);
        store.persistMonthlyTotals(fixture.source().getId(), monthly);
        store.persistOriginCatalogEntry(fixture.source().getId(), origin);

        assertThat(accountAttributes.count()).isEqualTo(1);
        assertThat(entryMetadata.count()).isEqualTo(1);
        assertThat(dailyTotals.count()).isEqualTo(1);
        assertThat(monthlyTotals.count()).isEqualTo(1);
        assertThat(originCatalog.count()).isEqualTo(1);

        var storedDaily = dailyTotals.findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndDayAndEntryTypeCodeAndSupersededAtIsNull(
                fixture.source().getId(), "1", "100", LocalDate.of(2026, 7, 10), "NORMAL").orElseThrow();
        assertThat(storedDaily.getDebitTotal()).isEqualByComparingTo("10.1000");
        assertThat(storedDaily.getCreditTotal()).isEqualByComparingTo("0.0001");

        var storedMonthly = monthlyTotals
                .findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndMonthAndEntryTypeCodeAndSupersededAtIsNull(
                        fixture.source().getId(), "1", "100", LocalDate.of(2026, 7, 1), "NORMAL")
                .orElseThrow();
        assertThat(storedMonthly.getDebitTotal()).isEqualByComparingTo("100.1000");
        assertThat(storedMonthly.getCreditTotal()).isEqualByComparingTo("20.0001");
    }

    @Test
    void shouldReplayNanosecondSourceTimestampAfterDatabaseRoundTrip() {
        var fixture = fixture("NANO");
        var metadata = new CanonicalEntrySourceMetadata(
                "entry-nano",
                Instant.parse("2026-07-10T12:00:00.123456789Z"),
                "H1",
                "ORIG",
                "NORMAL",
                "QUESTOR",
                "B1",
                "DOC1",
                "OG1",
                "TX1",
                "1");

        store.persistEntrySourceMetadata(fixture.source().getId(), metadata);
        entityManager.flush();
        entityManager.clear();

        store.persistEntrySourceMetadata(fixture.source().getId(), metadata);

        var stored = entryMetadata
                .findByAccountingSourceIdAndSourceEntryKey(fixture.source().getId(), "entry-nano")
                .orElseThrow();
        assertThat(stored.getSourceRecordedAt())
                .isEqualTo(Instant.parse("2026-07-10T12:00:00.123456Z"));
        assertThat(entryMetadata.count()).isEqualTo(1);
    }

    @Test
    void shouldRejectDivergentContentForTheSameNaturalIdentity() {
        var fixture = fixture("B");

        store.persistAccountSourceAttributes(
                fixture.source().getId(),
                canonicalAccount("100", "1.1.01", "Original"));
        store.persistEntrySourceMetadata(
                fixture.source().getId(),
                metadata("entry-1", "ORIG"));
        store.persistDailyTotals(
                fixture.source().getId(),
                new CanonicalAccountDailyDebitCreditTotals(
                        "1", "100", LocalDate.of(2026, 7, 10), "NORMAL",
                        BigDecimal.ONE, BigDecimal.ZERO));
        store.persistMonthlyTotals(
                fixture.source().getId(),
                new CanonicalAccountMonthlyDebitCreditTotals(
                        "1", "100", YearMonth.of(2026, 7), "NORMAL",
                        BigDecimal.TEN, BigDecimal.ZERO));
        store.persistOriginCatalogEntry(
                fixture.source().getId(),
                new CanonicalOriginCatalogEntry("ORIG", "Original"));

        assertThatThrownBy(() -> store.persistAccountSourceAttributes(
                fixture.source().getId(),
                canonicalAccount("100", "9.9", "Changed")))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
        assertThatThrownBy(() -> store.persistEntrySourceMetadata(
                fixture.source().getId(),
                metadata("entry-1", "OTHER")))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
        assertThatThrownBy(() -> store.persistDailyTotals(
                fixture.source().getId(),
                new CanonicalAccountDailyDebitCreditTotals(
                        "1", "100", LocalDate.of(2026, 7, 10), "NORMAL",
                        new BigDecimal("2"), BigDecimal.ZERO)))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
        assertThatThrownBy(() -> store.persistMonthlyTotals(
                fixture.source().getId(),
                new CanonicalAccountMonthlyDebitCreditTotals(
                        "1", "100", YearMonth.of(2026, 7), "NORMAL",
                        new BigDecimal("20"), BigDecimal.ZERO)))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
        assertThatThrownBy(() -> store.persistOriginCatalogEntry(
                fixture.source().getId(),
                new CanonicalOriginCatalogEntry("ORIG", "Changed")))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
    }

    @Test
    void shouldPersistTrialBalanceReplayIdempotentlyAndRejectDivergence() {
        var fixture = fixture("TB");
        var start = LocalDate.of(2026, 5, 1);
        var end = LocalDate.of(2026, 5, 31);
        var snapshot = new CanonicalTrialBalanceSnapshot(
                start,
                end,
                java.util.List.of(new CanonicalTrialBalanceRow(
                        "100",
                        new BigDecimal("-20.0000"),
                        new BigDecimal("5.1000"),
                        new BigDecimal("2.0000"),
                        new BigDecimal("-3.1000"),
                        new BigDecimal("-23.1000"))));

        store.persistTrialBalance(fixture.source().getId(), snapshot);
        entityManager.flush();
        entityManager.clear();
        store.persistTrialBalance(fixture.source().getId(), snapshot);

        assertThat(trialBalanceSnapshots.count()).isEqualTo(1);
        assertThat(trialBalanceRows.count()).isEqualTo(1);
        var storedSnapshot = trialBalanceSnapshots
                .findByAccountingSourceIdAndPeriodStartAndPeriodEndAndSupersededAtIsNull(
                        fixture.source().getId(), start, end)
                .orElseThrow();
        var stored = trialBalanceRows.findAllBySnapshotIdOrderBySourceAccountIdAsc(storedSnapshot.getId()).getFirst();
        assertThat(stored.getOpeningBalance()).isEqualByComparingTo("-20.0000");
        assertThat(stored.getDebitTotal()).isEqualByComparingTo("5.1000");
        assertThat(stored.getClosingBalance()).isEqualByComparingTo("-23.1000");

        var divergent = new CanonicalTrialBalanceSnapshot(
                start,
                end,
                java.util.List.of(new CanonicalTrialBalanceRow(
                        "100",
                        new BigDecimal("-20.0000"),
                        new BigDecimal("9.9999"),
                        new BigDecimal("2.0000"),
                        new BigDecimal("-7.9999"),
                        new BigDecimal("-27.9999"))));

        assertThatThrownBy(() -> store.persistTrialBalance(fixture.source().getId(), divergent))
                .isInstanceOf(CanonicalPersistenceConflictException.class);
    }

    @Test
    void shouldVersionDailyScopeIncludingRowsRemovedByTheSourceAndReplayIdempotently() {
        var fixture = fixture("REV-D");
        var start = LocalDate.of(2026, 7, 1);
        var end = LocalDate.of(2026, 7, 31);
        var run1 = completedSyncRun(fixture.source(), start, end);
        var run2 = completedSyncRun(fixture.source(), start, end);
        var run3 = completedSyncRun(fixture.source(), start, end);
        var firstPublishedAt = Instant.parse("2026-08-01T10:00:00Z");
        var secondPublishedAt = Instant.parse("2026-08-02T10:00:00Z");

        var first = java.util.List.of(
                new CanonicalAccountDailyDebitCreditTotals(
                        "1", "100", LocalDate.of(2026, 7, 10), "LN",
                        new BigDecimal("10.0000"), BigDecimal.ZERO),
                new CanonicalAccountDailyDebitCreditTotals(
                        "2", "100", LocalDate.of(2026, 7, 11), "LN",
                        new BigDecimal("20.0000"), BigDecimal.ZERO));

        store.replaceDailyTotalsScope(
                fixture.source().getId(), start, end, run1, firstPublishedAt, first);

        var changed = java.util.List.of(
                new CanonicalAccountDailyDebitCreditTotals(
                        "1", "100", LocalDate.of(2026, 7, 10), "LN",
                        new BigDecimal("15.0000"), BigDecimal.ZERO));

        store.replaceDailyTotalsScope(
                fixture.source().getId(), start, end, run2, secondPublishedAt, changed);
        entityManager.flush();
        entityManager.clear();

        assertThat(dailyTotals.count()).isEqualTo(3);
        var current = dailyTotals.findAllByAccountingSourceIdAndDayBetweenAndSupersededAtIsNull(
                fixture.source().getId(), start, end);
        assertThat(current).singleElement().satisfies(row -> {
            assertThat(row.getEstablishmentCode()).isEqualTo("1");
            assertThat(row.getDebitTotal()).isEqualByComparingTo("15.0000");
            assertThat(row.getPublishedBySyncRunId()).isEqualTo(run2);
            assertThat(row.getSupersededAt()).isNull();
        });

        var historical = dailyTotals.findAll().stream()
                .filter(row -> row.getSupersededAt() != null)
                .toList();
        assertThat(historical).hasSize(2).allSatisfy(row -> {
            assertThat(row.getSupersededBySyncRunId()).isEqualTo(run2);
            assertThat(row.getSupersededAt()).isEqualTo(secondPublishedAt);
        });

        // Same complete source scope is a replay, not a third financial revision.
        store.replaceDailyTotalsScope(
                fixture.source().getId(),
                start,
                end,
                run3,
                Instant.parse("2026-08-03T10:00:00Z"),
                changed);
        assertThat(dailyTotals.count()).isEqualTo(3);
        assertThat(dailyTotals.findAllByAccountingSourceIdAndDayBetweenAndSupersededAtIsNull(
                fixture.source().getId(), start, end))
                .singleElement()
                .extracting(AccountingDailyDebitCreditTotals::getPublishedBySyncRunId)
                .isEqualTo(run2);
    }

    @Test
    void shouldVersionMonthlyScopeInsteadOfConflictingOnChangedSourceTotals() {
        var fixture = fixture("REV-M");
        var start = LocalDate.of(2026, 7, 1);
        var end = LocalDate.of(2026, 7, 31);
        var run1 = completedSyncRun(fixture.source(), start, end);
        var run2 = completedSyncRun(fixture.source(), start, end);

        store.replaceMonthlyTotalsScope(
                fixture.source().getId(),
                start,
                end,
                run1,
                Instant.parse("2026-08-01T10:00:00Z"),
                java.util.List.of(new CanonicalAccountMonthlyDebitCreditTotals(
                        "1", "100", YearMonth.of(2026, 7), "LN",
                        new BigDecimal("100.0000"), new BigDecimal("10.0000"))));

        store.replaceMonthlyTotalsScope(
                fixture.source().getId(),
                start,
                end,
                run2,
                Instant.parse("2026-08-02T10:00:00Z"),
                java.util.List.of(new CanonicalAccountMonthlyDebitCreditTotals(
                        "1", "100", YearMonth.of(2026, 7), "LN",
                        new BigDecimal("130.0000"), new BigDecimal("10.0000"))));
        entityManager.flush();
        entityManager.clear();

        assertThat(monthlyTotals.count()).isEqualTo(2);
        var current = monthlyTotals.findAllByAccountingSourceIdAndMonthBetweenAndSupersededAtIsNull(
                fixture.source().getId(), start, end);
        assertThat(current).singleElement().satisfies(row -> {
            assertThat(row.getDebitTotal()).isEqualByComparingTo("130.0000");
            assertThat(row.getPublishedBySyncRunId()).isEqualTo(run2);
        });
        assertThat(monthlyTotals.findAll().stream().filter(row -> row.getSupersededAt() != null))
                .singleElement()
                .extracting(AccountingMonthlyDebitCreditTotals::getSupersededBySyncRunId)
                .isEqualTo(run2);
    }

    @Test
    void shouldVersionChangedTrialBalanceAndKeepOnlyLatestSnapshotCurrent() {
        var fixture = fixture("REV-TB");
        var start = LocalDate.of(2026, 5, 1);
        var end = LocalDate.of(2026, 5, 31);
        var run1 = completedSyncRun(fixture.source(), start, end);
        var run2 = completedSyncRun(fixture.source(), start, end);
        var run3 = completedSyncRun(fixture.source(), start, end);

        var first = new CanonicalTrialBalanceSnapshot(
                start,
                end,
                java.util.List.of(new CanonicalTrialBalanceRow(
                        "100",
                        new BigDecimal("10.0000"),
                        new BigDecimal("5.0000"),
                        new BigDecimal("2.0000"),
                        new BigDecimal("3.0000"),
                        new BigDecimal("13.0000"))));
        var changed = new CanonicalTrialBalanceSnapshot(
                start,
                end,
                java.util.List.of(new CanonicalTrialBalanceRow(
                        "100",
                        new BigDecimal("12.0000"),
                        new BigDecimal("5.0000"),
                        new BigDecimal("2.0000"),
                        new BigDecimal("3.0000"),
                        new BigDecimal("15.0000"))));

        store.replaceTrialBalanceSnapshot(
                fixture.source().getId(), run1, Instant.parse("2026-06-01T10:00:00Z"), first);
        store.replaceTrialBalanceSnapshot(
                fixture.source().getId(), run2, Instant.parse("2026-06-02T10:00:00Z"), changed);
        entityManager.flush();
        entityManager.clear();

        assertThat(trialBalanceSnapshots.count()).isEqualTo(2);
        assertThat(trialBalanceRows.count()).isEqualTo(2);

        var current = trialBalanceSnapshots
                .findByAccountingSourceIdAndPeriodStartAndPeriodEndAndSupersededAtIsNull(
                        fixture.source().getId(), start, end)
                .orElseThrow();
        assertThat(current.getPublishedBySyncRunId()).isEqualTo(run2);
        assertThat(trialBalanceRows.findAllBySnapshotIdOrderBySourceAccountIdAsc(current.getId()))
                .singleElement()
                .extracting(AccountingTrialBalanceRow::getClosingBalance)
                .isEqualTo(new BigDecimal("15.0000"));

        var superseded = trialBalanceSnapshots.findAll().stream()
                .filter(snapshot -> snapshot.getSupersededAt() != null)
                .toList();
        assertThat(superseded).singleElement().satisfies(snapshot -> {
            assertThat(snapshot.getSupersededBySyncRunId()).isEqualTo(run2);
            assertThat(snapshot.getSupersededAt()).isEqualTo(Instant.parse("2026-06-02T10:00:00Z"));
        });

        store.replaceTrialBalanceSnapshot(
                fixture.source().getId(), run3, Instant.parse("2026-06-03T10:00:00Z"), changed);
        assertThat(trialBalanceSnapshots.count()).isEqualTo(2);
    }

    @Test
    void shouldDeduplicateEquivalentAggregateRowsByNumericMoneyValue() {
        var fixture = fixture("REV-DUP");
        var start = LocalDate.of(2026, 7, 1);
        var end = LocalDate.of(2026, 7, 31);
        var run = completedSyncRun(fixture.source(), start, end);

        store.replaceDailyTotalsScope(
                fixture.source().getId(),
                start,
                end,
                run,
                Instant.parse("2026-08-01T10:00:00Z"),
                java.util.List.of(
                        new CanonicalAccountDailyDebitCreditTotals(
                                "1", "100", LocalDate.of(2026, 7, 10), "LN",
                                new BigDecimal("10.0"), new BigDecimal("2.00")),
                        new CanonicalAccountDailyDebitCreditTotals(
                                "1", "100", LocalDate.of(2026, 7, 10), "LN",
                                new BigDecimal("10.0000"), new BigDecimal("2.0000"))));

        store.replaceMonthlyTotalsScope(
                fixture.source().getId(),
                start,
                end,
                run,
                Instant.parse("2026-08-01T10:00:00Z"),
                java.util.List.of(
                        new CanonicalAccountMonthlyDebitCreditTotals(
                                "1", "100", YearMonth.of(2026, 7), "LN",
                                new BigDecimal("10.0"), new BigDecimal("2.00")),
                        new CanonicalAccountMonthlyDebitCreditTotals(
                                "1", "100", YearMonth.of(2026, 7), "LN",
                                new BigDecimal("10.0000"), new BigDecimal("2.0000"))));

        assertThat(dailyTotals.findAllByAccountingSourceIdAndDayBetweenAndSupersededAtIsNull(
                fixture.source().getId(), start, end)).hasSize(1);
        assertThat(monthlyTotals.findAllByAccountingSourceIdAndMonthBetweenAndSupersededAtIsNull(
                fixture.source().getId(), start, end)).hasSize(1);
    }

    @Test
    void shouldRejectNegativeDebitCreditTotalsAtTheDatabaseBoundary() {
        var fixture = fixture("D1");

        assertThatThrownBy(() -> jdbc.update(
                """
                INSERT INTO accounting_daily_debit_credit_totals(
                    id, accounting_source_id, establishment_code, source_account_id,
                    day, entry_type_code, debit_total, credit_total)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                fixture.source().getId(),
                "1",
                "100",
                LocalDate.of(2026, 7, 10),
                "NORMAL",
                new BigDecimal("-0.0001"),
                BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldRejectMonthlyTotalsOutsideTheFirstDayOfTheMonth() {
        var fixture = fixture("D2");

        assertThatThrownBy(() -> jdbc.update(
                """
                INSERT INTO accounting_monthly_debit_credit_totals(
                    id, accounting_source_id, establishment_code, source_account_id,
                    month_start, entry_type_code, debit_total, credit_total)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                fixture.source().getId(),
                "1",
                "100",
                LocalDate.of(2026, 7, 2),
                "NORMAL",
                BigDecimal.ONE,
                BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldRejectAccountAttributesWithoutAnAccountInTheSameSource() {
        var fixture = fixture("D3");

        assertThatThrownBy(() -> jdbc.update(
                """
                INSERT INTO accounting_account_source_attributes(
                    id, accounting_source_id, source_account_id, classification_code,
                    account_type, calculation_type, balance_nature, balance_control, show_in_balance_sheet)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                fixture.source().getId(),
                "missing-account",
                "1",
                "ANALYTIC",
                "NORMAL",
                "CREDIT",
                "STANDARD",
                "YES"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldScopeTheSameCanonicalIdentitiesByAccountingSource() {
        var first = fixture("C1");
        var second = fixture("C2");

        store.persistAccountSourceAttributes(first.source().getId(), canonicalAccount("100", "1", "First"));
        store.persistAccountSourceAttributes(second.source().getId(), canonicalAccount("100", "2", "Second"));
        store.persistEntrySourceMetadata(first.source().getId(), metadata("entry-1", "ORIG"));
        store.persistEntrySourceMetadata(second.source().getId(), metadata("entry-1", "ORIG"));

        assertThat(accountAttributes.count()).isEqualTo(2);
        assertThat(entryMetadata.count()).isEqualTo(2);
        assertThat(accountAttributes.findByAccountingSourceIdAndSourceAccountId(first.source().getId(), "100"))
                .get().extracting(AccountingAccountSourceAttributes::getClassificationCode).isEqualTo("1");
        assertThat(accountAttributes.findByAccountingSourceIdAndSourceAccountId(second.source().getId(), "100"))
                .get().extracting(AccountingAccountSourceAttributes::getClassificationCode).isEqualTo("2");
    }

    private UUID completedSyncRun(AccountingSource source, LocalDate startDate, LocalDate endDate) {
        var runId = UUID.randomUUID();
        var requestedAt = java.time.OffsetDateTime.parse("2026-07-01T00:00:00Z");
        var finishedAt = requestedAt.plusSeconds(1);
        jdbc.update(
                """
                INSERT INTO sync_runs(
                    id, accounting_source_id, requested_by_user_id, idempotency_key,
                    mode, status, start_date, end_date, requested_at, started_at, finished_at,
                    read_count, imported_count, skipped_count, version)
                VALUES (?, ?, ?, ?, 'INITIAL', 'SUCCEEDED', ?, ?, ?, ?, ?, 0, 0, 0, 0)
                """,
                runId,
                source.getId(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                startDate,
                endDate,
                requestedAt,
                requestedAt,
                finishedAt);
        return runId;
    }

    private Fixture fixture(String suffix) {
        var company = companies.saveAndFlush(
                new Company("Synthetic C2.2 " + suffix, syntheticCnpj(suffix)));
        var source = sources.saveAndFlush(
                new AccountingSource(company, AccountingSourceType.QUESTOR, "synthetic-" + suffix, true));
        var account = accounts.saveAndFlush(
                new AccountingAccount(source, "100", "1.100", "Synthetic account " + suffix));
        return new Fixture(source, account);
    }

    private CanonicalAccountingAccount canonicalAccount(
            String sourceAccountId,
            String classificationCode,
            String description) {
        return new CanonicalAccountingAccount(
                sourceAccountId,
                classificationCode,
                description,
                new SourceAccountCodes(
                        "ANALYTIC",
                        "NORMAL",
                        "CREDIT",
                        "STANDARD",
                        "YES",
                        null,
                        null));
    }

    private CanonicalEntrySourceMetadata metadata(String sourceEntryKey, String originCode) {
        return new CanonicalEntrySourceMetadata(
                sourceEntryKey,
                Instant.parse("2026-07-10T12:00:00Z"),
                "H1",
                originCode,
                "NORMAL",
                "QUESTOR",
                "B1",
                "DOC1",
                "OG1",
                "TX1",
                "1");
    }

    private String syntheticCnpj(String suffix) {
        int value = Math.abs(suffix.hashCode() % 900000) + 100000;
        return String.format("77%06d0001%02d", value, Math.abs(suffix.hashCode() % 90) + 10);
    }

    private record Fixture(AccountingSource source, AccountingAccount account) {
    }
}
