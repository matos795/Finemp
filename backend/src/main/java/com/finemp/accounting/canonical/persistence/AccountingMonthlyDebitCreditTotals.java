package com.finemp.accounting.canonical.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounting_monthly_debit_credit_totals")
public class AccountingMonthlyDebitCreditTotals {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "accounting_source_id", nullable = false, updatable = false)
    private UUID accountingSourceId;
    @Column(name = "establishment_code", nullable = false, updatable = false)
    private String establishmentCode;
    @Column(name = "source_account_id", nullable = false, updatable = false)
    private String sourceAccountId;
    @Column(name = "month_start", nullable = false, updatable = false)
    private LocalDate month;
    @Column(name = "entry_type_code", nullable = false, updatable = false)
    private String entryTypeCode;
    @Column(name = "debit_total", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal debitTotal;
    @Column(name = "credit_total", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal creditTotal;

    @Column(name = "published_by_sync_run_id", updatable = false)
    private UUID publishedBySyncRunId;
    @Column(name = "published_at", updatable = false)
    private Instant publishedAt;
    @Column(name = "superseded_by_sync_run_id")
    private UUID supersededBySyncRunId;
    @Column(name = "superseded_at")
    private Instant supersededAt;

    protected AccountingMonthlyDebitCreditTotals() {}

    AccountingMonthlyDebitCreditTotals(
            UUID accountingSourceId,
            String establishmentCode,
            String sourceAccountId,
            LocalDate month,
            String entryTypeCode,
            BigDecimal debitTotal,
            BigDecimal creditTotal) {
        this(
                accountingSourceId,
                establishmentCode,
                sourceAccountId,
                month,
                entryTypeCode,
                debitTotal,
                creditTotal,
                null,
                null);
    }

    AccountingMonthlyDebitCreditTotals(
            UUID accountingSourceId,
            String establishmentCode,
            String sourceAccountId,
            LocalDate month,
            String entryTypeCode,
            BigDecimal debitTotal,
            BigDecimal creditTotal,
            UUID publishedBySyncRunId,
            Instant publishedAt) {
        this.accountingSourceId = accountingSourceId;
        this.establishmentCode = establishmentCode;
        this.sourceAccountId = sourceAccountId;
        this.month = month;
        this.entryTypeCode = entryTypeCode;
        this.debitTotal = debitTotal;
        this.creditTotal = creditTotal;
        this.publishedBySyncRunId = publishedBySyncRunId;
        this.publishedAt = publishedAt;
    }

    void supersede(UUID syncRunId, Instant at) {
        if (supersededAt != null || supersededBySyncRunId != null) {
            throw new IllegalStateException("Monthly total revision already superseded.");
        }
        supersededBySyncRunId = Objects.requireNonNull(syncRunId, "syncRunId");
        supersededAt = Objects.requireNonNull(at, "at");
    }

    public UUID getId() { return id; }
    public UUID getAccountingSourceId() { return accountingSourceId; }
    public String getEstablishmentCode() { return establishmentCode; }
    public String getSourceAccountId() { return sourceAccountId; }
    public LocalDate getMonth() { return month; }
    public String getEntryTypeCode() { return entryTypeCode; }
    public BigDecimal getDebitTotal() { return debitTotal; }
    public BigDecimal getCreditTotal() { return creditTotal; }
    public UUID getPublishedBySyncRunId() { return publishedBySyncRunId; }
    public Instant getPublishedAt() { return publishedAt; }
    public UUID getSupersededBySyncRunId() { return supersededBySyncRunId; }
    public Instant getSupersededAt() { return supersededAt; }
}
