package com.finemp.accounting.classification.importing;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounting_classification_import_batches")
public class AccountingClassificationImportBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "accounting_source_id", nullable = false)
    private UUID accountingSourceId;

    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountingClassificationImportBatchStatus status;

    @Column(name = "applied_by_user_id", nullable = false)
    private UUID appliedByUserId;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "reverted_by_user_id")
    private UUID revertedByUserId;

    @Column(name = "reverted_at")
    private Instant revertedAt;

    @Column(name = "classified_count", nullable = false)
    private int classifiedCount;

    @Column(name = "reclassified_count", nullable = false)
    private int reclassifiedCount;

    protected AccountingClassificationImportBatch() {
    }

    public AccountingClassificationImportBatch(
            UUID companyId,
            UUID accountingSourceId,
            String fileSha256,
            UUID appliedByUserId,
            Instant appliedAt,
            int classifiedCount,
            int reclassifiedCount) {
        this.companyId = Objects.requireNonNull(companyId);
        this.accountingSourceId = Objects.requireNonNull(accountingSourceId);
        this.fileSha256 = Objects.requireNonNull(fileSha256);
        this.appliedByUserId = Objects.requireNonNull(appliedByUserId);
        this.appliedAt = Objects.requireNonNull(appliedAt);
        this.classifiedCount = classifiedCount;
        this.reclassifiedCount = reclassifiedCount;
        this.status = AccountingClassificationImportBatchStatus.APPLIED;
    }

    public void markReverted(UUID actorId, Instant now) {
        if (status != AccountingClassificationImportBatchStatus.APPLIED) {
            throw new IllegalStateException("Import batch is not applied.");
        }
        revertedByUserId = Objects.requireNonNull(actorId);
        revertedAt = Objects.requireNonNull(now);
        status = AccountingClassificationImportBatchStatus.REVERTED;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public UUID getAccountingSourceId() { return accountingSourceId; }
    public String getFileSha256() { return fileSha256; }
    public AccountingClassificationImportBatchStatus getStatus() { return status; }
    public UUID getAppliedByUserId() { return appliedByUserId; }
    public Instant getAppliedAt() { return appliedAt; }
    public UUID getRevertedByUserId() { return revertedByUserId; }
    public Instant getRevertedAt() { return revertedAt; }
    public int getClassifiedCount() { return classifiedCount; }
    public int getReclassifiedCount() { return reclassifiedCount; }
}
