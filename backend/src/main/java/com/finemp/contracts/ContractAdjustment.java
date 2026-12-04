package com.finemp.contracts;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Reajuste aplicado a um contrato (#810): fato datado e auditável, nunca alterado nem apagado. */
@Entity
@Table(name = "contract_adjustments")
public class ContractAdjustment {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "contract_id", nullable = false, updatable = false)
    private UUID contractId;

    @Column(name = "adjustment_date", nullable = false, updatable = false)
    private LocalDate adjustmentDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "index_type", length = 20, updatable = false)
    private EconomicIndexType indexType;

    @Column(nullable = false, precision = 9, scale = 4, updatable = false)
    private BigDecimal percent;

    @Column(name = "from_amount", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal fromAmount;

    @Column(name = "to_amount", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal toAmount;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private Instant appliedAt;

    @Column(name = "applied_by", nullable = false, updatable = false)
    private UUID appliedBy;

    protected ContractAdjustment() { }

    public ContractAdjustment(
            UUID companyId,
            UUID contractId,
            LocalDate adjustmentDate,
            EconomicIndexType indexType,
            BigDecimal percent,
            BigDecimal fromAmount,
            BigDecimal toAmount,
            Instant appliedAt,
            UUID appliedBy) {
        if (companyId == null || contractId == null || adjustmentDate == null || percent == null
                || fromAmount == null || toAmount == null || appliedAt == null || appliedBy == null) {
            throw new IllegalArgumentException("Reajuste contratual inválido.");
        }
        this.id = UUID.randomUUID();
        this.companyId = companyId;
        this.contractId = contractId;
        this.adjustmentDate = adjustmentDate;
        this.indexType = indexType;
        this.percent = percent;
        this.fromAmount = fromAmount;
        this.toAmount = toAmount;
        this.appliedAt = appliedAt;
        this.appliedBy = appliedBy;
    }

    public ContractEffectiveAmountResolver.AppliedAdjustment applied() {
        return new ContractEffectiveAmountResolver.AppliedAdjustment(
                adjustmentDate, fromAmount, toAmount, appliedAt);
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public UUID getContractId() { return contractId; }
    public LocalDate getAdjustmentDate() { return adjustmentDate; }
    public EconomicIndexType getIndexType() { return indexType; }
    public BigDecimal getPercent() { return percent; }
    public BigDecimal getFromAmount() { return fromAmount; }
    public BigDecimal getToAmount() { return toAmount; }
    public Instant getAppliedAt() { return appliedAt; }
    public UUID getAppliedBy() { return appliedBy; }
}
