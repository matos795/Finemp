package com.finemp.accounting.canonical.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "accounting_trial_balance_rows")
public class AccountingTrialBalanceRow {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false, updatable = false)
    private AccountingTrialBalanceSnapshot snapshot;

    @Column(name = "accounting_source_id", nullable = false, updatable = false)
    private UUID accountingSourceId;

    @Column(name = "source_account_id", nullable = false, updatable = false)
    private String sourceAccountId;

    @Column(name = "opening_balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal openingBalance;

    @Column(name = "debit_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal debitTotal;

    @Column(name = "credit_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditTotal;

    @Column(name = "movement", nullable = false, precision = 19, scale = 4)
    private BigDecimal movement;

    @Column(name = "closing_balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal closingBalance;

    protected AccountingTrialBalanceRow() {}

    AccountingTrialBalanceRow(
            AccountingTrialBalanceSnapshot snapshot,
            UUID accountingSourceId,
            String sourceAccountId,
            BigDecimal openingBalance,
            BigDecimal debitTotal,
            BigDecimal creditTotal,
            BigDecimal movement,
            BigDecimal closingBalance) {
        this.snapshot = snapshot;
        this.accountingSourceId = accountingSourceId;
        this.sourceAccountId = sourceAccountId;
        this.openingBalance = openingBalance;
        this.debitTotal = debitTotal;
        this.creditTotal = creditTotal;
        this.movement = movement;
        this.closingBalance = closingBalance;
    }

    public UUID getId() { return id; }
    public AccountingTrialBalanceSnapshot getSnapshot() { return snapshot; }
    public UUID getAccountingSourceId() { return accountingSourceId; }
    public String getSourceAccountId() { return sourceAccountId; }
    public BigDecimal getOpeningBalance() { return openingBalance; }
    public BigDecimal getDebitTotal() { return debitTotal; }
    public BigDecimal getCreditTotal() { return creditTotal; }
    public BigDecimal getMovement() { return movement; }
    public BigDecimal getClosingBalance() { return closingBalance; }
}
