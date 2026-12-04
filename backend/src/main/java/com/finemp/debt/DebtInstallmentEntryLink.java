package com.finemp.debt;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Vínculo auditável parcela ↔ FinancialEntry (#772). Dinheiro e baixa ficam no lançamento. */
@Entity
@Table(name = "debt_installment_entry_links")
public class DebtInstallmentEntryLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "debt_installment_id", nullable = false, updatable = false)
    private DebtInstallment installment;

    @Column(name = "financial_entry_id", nullable = false, updatable = false)
    private UUID financialEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private DebtInstallmentComponent component;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    protected DebtInstallmentEntryLink() {
    }

    DebtInstallmentEntryLink(
            Company company,
            DebtInstallment installment,
            UUID financialEntryId,
            DebtInstallmentComponent component,
            UUID createdByUserId,
            Instant createdAt) {
        if (company == null || installment == null || financialEntryId == null
                || component == null || createdByUserId == null || createdAt == null) {
            throw new IllegalArgumentException("Vínculo de parcela inválido.");
        }
        this.company = company;
        this.installment = installment;
        this.financialEntryId = financialEntryId;
        this.component = component;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public DebtInstallment getInstallment() { return installment; }
    public UUID getFinancialEntryId() { return financialEntryId; }
    public DebtInstallmentComponent getComponent() { return component; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getCreatedByUserId() { return createdByUserId; }
}
