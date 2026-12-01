package com.finemp.accounting.classification.importing;

import jakarta.persistence.*;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounting_classification_import_changes")
public class AccountingClassificationImportChange {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private AccountingClassificationImportBatch batch;

    @Column(name = "accounting_account_id", nullable = false)
    private UUID accountingAccountId;

    @Column(name = "previous_dre_classification_id")
    private UUID previousDreClassificationId;

    @Column(name = "applied_dre_classification_id", nullable = false)
    private UUID appliedDreClassificationId;

    @Column(name = "applied_account_classification_id", nullable = false)
    private UUID appliedAccountClassificationId;

    @Column(name = "applied_classification_version", nullable = false)
    private long appliedClassificationVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 20)
    private AccountingClassificationImportAction action;

    protected AccountingClassificationImportChange() {
    }

    public AccountingClassificationImportChange(
            AccountingClassificationImportBatch batch,
            UUID accountingAccountId,
            UUID previousDreClassificationId,
            UUID appliedDreClassificationId,
            UUID appliedAccountClassificationId,
            long appliedClassificationVersion,
            AccountingClassificationImportAction action) {
        this.batch = Objects.requireNonNull(batch);
        this.accountingAccountId = Objects.requireNonNull(accountingAccountId);
        this.previousDreClassificationId = previousDreClassificationId;
        this.appliedDreClassificationId = Objects.requireNonNull(appliedDreClassificationId);
        this.appliedAccountClassificationId = Objects.requireNonNull(appliedAccountClassificationId);
        if (appliedClassificationVersion < 0) {
            throw new IllegalArgumentException("Invalid applied classification version.");
        }
        this.appliedClassificationVersion = appliedClassificationVersion;
        this.action = Objects.requireNonNull(action);

        if (action == AccountingClassificationImportAction.CLASSIFIED && previousDreClassificationId != null) {
            throw new IllegalArgumentException("A new classification has no previous classification.");
        }
        if (action == AccountingClassificationImportAction.RECLASSIFIED && previousDreClassificationId == null) {
            throw new IllegalArgumentException("A reclassification requires the previous classification.");
        }
    }

    public UUID getId() { return id; }
    public AccountingClassificationImportBatch getBatch() { return batch; }
    public UUID getAccountingAccountId() { return accountingAccountId; }
    public UUID getPreviousDreClassificationId() { return previousDreClassificationId; }
    public UUID getAppliedDreClassificationId() { return appliedDreClassificationId; }
    public UUID getAppliedAccountClassificationId() { return appliedAccountClassificationId; }
    public long getAppliedClassificationVersion() { return appliedClassificationVersion; }
    public AccountingClassificationImportAction getAction() { return action; }
}
