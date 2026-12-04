package com.finemp.finance.reporting.balance;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "managerial_balance_adjustments")
public class ManagerialBalanceAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @Column(nullable = false, length = 160)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_group", nullable = false, length = 32)
    private ManagerialBalanceAdjustmentGroup group;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ManagerialBalanceAdjustment() {
    }

    public ManagerialBalanceAdjustment(
            Company company,
            String description,
            ManagerialBalanceAdjustmentGroup group,
            BigDecimal amount,
            LocalDate validFrom,
            LocalDate validUntil) {
        if (company == null) throw invalid();
        this.company = company;
        replace(description, group, amount, validFrom, validUntil);
        this.active = true;
    }

    public void replace(
            String description,
            ManagerialBalanceAdjustmentGroup group,
            BigDecimal amount,
            LocalDate validFrom,
            LocalDate validUntil) {
        if (description == null
                || description.trim().length() < 2
                || group == null
                || amount == null
                || amount.signum() <= 0
                || validFrom == null
                || validUntil != null && validUntil.isBefore(validFrom)) {
            throw invalid();
        }
        this.description = description.trim();
        this.group = group;
        this.amount = amount;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public boolean isEffectiveAt(LocalDate date) {
        if (date == null) throw invalid();
        return !validFrom.isAfter(date)
                && (validUntil == null || !validUntil.isBefore(date));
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
    public String getDescription() { return description; }
    public ManagerialBalanceAdjustmentGroup getGroup() { return group; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidUntil() { return validUntil; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Complemento patrimonial gerencial inválido.");
    }
}
