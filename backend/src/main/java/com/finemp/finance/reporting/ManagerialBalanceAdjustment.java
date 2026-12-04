package com.finemp.finance.reporting;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_group", nullable = false, length = 48)
    private ManagerialBalanceAdjustmentGroup group;

    @Column(nullable = false, length = 160)
    private String description;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ManagerialBalanceAdjustment() {}

    ManagerialBalanceAdjustment(Company company, Values values) {
        if (company == null || values == null) throw invalid();
        this.company = company;
        replace(values);
    }

    void replace(Values values) {
        if (values == null) throw invalid();
        this.group = values.group();
        this.description = values.description();
        this.amount = values.amount();
        this.validFrom = values.validFrom();
        this.validUntil = values.validUntil();
    }

    void deactivate() { active = false; }

    boolean appliesOn(LocalDate asOf) {
        return active
                && !validFrom.isAfter(asOf)
                && (validUntil == null || !validUntil.isBefore(asOf));
    }

    @PrePersist
    void created() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void updated() { updatedAt = Instant.now(); }

    UUID getId() { return id; }
    Company getCompany() { return company; }
    ManagerialBalanceAdjustmentGroup getGroup() { return group; }
    String getDescription() { return description; }
    BigDecimal getAmount() { return amount; }
    LocalDate getValidFrom() { return validFrom; }
    LocalDate getValidUntil() { return validUntil; }
    boolean isActive() { return active; }
    long getVersion() { return version; }

    record Values(
            ManagerialBalanceAdjustmentGroup group,
            String description,
            BigDecimal amount,
            LocalDate validFrom,
            LocalDate validUntil) {}

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Complemento patrimonial inválido.");
    }
}
