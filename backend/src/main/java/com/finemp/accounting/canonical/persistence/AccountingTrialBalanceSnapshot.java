package com.finemp.accounting.canonical.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounting_trial_balance_snapshots")
public class AccountingTrialBalanceSnapshot {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "accounting_source_id", nullable = false, updatable = false)
    private UUID accountingSourceId;

    @Column(name = "period_start", nullable = false, updatable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false, updatable = false)
    private LocalDate periodEnd;

    @Column(name = "published_by_sync_run_id", updatable = false)
    private UUID publishedBySyncRunId;

    @Column(name = "published_at", updatable = false)
    private Instant publishedAt;

    @Column(name = "superseded_by_sync_run_id")
    private UUID supersededBySyncRunId;

    @Column(name = "superseded_at")
    private Instant supersededAt;

    protected AccountingTrialBalanceSnapshot() {}

    AccountingTrialBalanceSnapshot(UUID accountingSourceId, LocalDate periodStart, LocalDate periodEnd) {
        this(accountingSourceId, periodStart, periodEnd, null, null);
    }

    AccountingTrialBalanceSnapshot(
            UUID accountingSourceId,
            LocalDate periodStart,
            LocalDate periodEnd,
            UUID publishedBySyncRunId,
            Instant publishedAt) {
        this.accountingSourceId = accountingSourceId;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.publishedBySyncRunId = publishedBySyncRunId;
        this.publishedAt = publishedAt;
    }

    void supersede(UUID syncRunId, Instant at) {
        if (supersededAt != null || supersededBySyncRunId != null) {
            throw new IllegalStateException("Trial-balance revision already superseded.");
        }
        supersededBySyncRunId = Objects.requireNonNull(syncRunId, "syncRunId");
        supersededAt = Objects.requireNonNull(at, "at");
    }

    public UUID getId() { return id; }
    public UUID getAccountingSourceId() { return accountingSourceId; }
    public LocalDate getPeriodStart() { return periodStart; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public UUID getPublishedBySyncRunId() { return publishedBySyncRunId; }
    public Instant getPublishedAt() { return publishedAt; }
    public UUID getSupersededBySyncRunId() { return supersededBySyncRunId; }
    public Instant getSupersededAt() { return supersededAt; }
}
