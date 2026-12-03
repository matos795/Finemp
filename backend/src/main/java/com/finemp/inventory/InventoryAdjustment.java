package com.finemp.inventory;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "inventory_adjustments")
public class InventoryAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private InventoryProduct product;

    @Column(name = "movement_sequence", nullable = false, insertable = false, updatable = false)
    private long movementSequence;

    @Column(name = "adjustment_date", nullable = false)
    private LocalDate adjustmentDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private InventoryAdjustmentType type;

    @Column(name = "quantity_delta", nullable = false, precision = 19, scale = 3)
    private BigDecimal quantityDelta;

    @Column(name = "unit_cost", precision = 19, scale = 4)
    private BigDecimal unitCost;

    @Column(nullable = false, length = 120)
    private String reason;

    @Column(length = 500)
    private String note;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryAdjustment() {
    }

    public InventoryAdjustment(
            Company company,
            InventoryProduct product,
            LocalDate adjustmentDate,
            InventoryAdjustmentType type,
            BigDecimal quantityDelta,
            BigDecimal unitCost,
            String reason,
            String note) {
        if (company == null || product == null) throw invalid();
        this.company = company;
        this.product = product;
        replace(adjustmentDate, type, quantityDelta, unitCost, reason, note);
    }

    public void replace(
            LocalDate adjustmentDate,
            InventoryAdjustmentType type,
            BigDecimal quantityDelta,
            BigDecimal unitCost,
            String reason,
            String note) {
        if (adjustmentDate == null || type == null || quantityDelta == null || reason == null) {
            throw invalid();
        }
        this.adjustmentDate = adjustmentDate;
        this.type = type;
        this.quantityDelta = quantityDelta;
        this.unitCost = unitCost;
        this.reason = reason;
        this.note = note;
    }

    @PrePersist
    void created() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void updated() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public InventoryProduct getProduct() { return product; }
    public long getMovementSequence() { return movementSequence; }
    public LocalDate getAdjustmentDate() { return adjustmentDate; }
    public InventoryAdjustmentType getType() { return type; }
    public BigDecimal getQuantityDelta() { return quantityDelta; }
    public BigDecimal getUnitCost() { return unitCost; }
    public String getReason() { return reason; }
    public String getNote() { return note; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Ajuste de estoque inválido.");
    }
}
