package com.finemp.contracts;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Cobrança gerada ↔ lançamento financeiro (#896). Dinheiro/status continuam nos fatos de origem. */
@Entity
@Table(name = "billing_occurrence_entry_links")
public class BillingOccurrenceEntryLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "billing_occurrence_id", nullable = false, updatable = false)
    private BillingOccurrence occurrence;

    @Column(name = "financial_entry_id", nullable = false, updatable = false)
    private UUID financialEntryId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    protected BillingOccurrenceEntryLink() { }

    BillingOccurrenceEntryLink(
            Company company,
            BillingOccurrence occurrence,
            UUID financialEntryId,
            UUID createdByUserId,
            Instant createdAt) {
        if (company == null || occurrence == null || financialEntryId == null
                || createdByUserId == null || createdAt == null
                || !company.getId().equals(occurrence.getCompanyId())) {
            throw new IllegalArgumentException("Vínculo de cobrança inválido.");
        }
        this.company = company;
        this.occurrence = occurrence;
        this.financialEntryId = financialEntryId;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public BillingOccurrence getOccurrence() { return occurrence; }
    public UUID getFinancialEntryId() { return financialEntryId; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getCreatedByUserId() { return createdByUserId; }
}
