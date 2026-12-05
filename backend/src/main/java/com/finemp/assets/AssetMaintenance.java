package com.finemp.assets;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "asset_maintenances")
public class AssetMaintenance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false, updatable = false)
    private Asset asset;

    @Column(name = "maintenance_date", nullable = false)
    private LocalDate maintenanceDate;

    @Column(nullable = false, length = 250)
    private String description;

    @Column(precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "odometer_km")
    private Integer odometerKm;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    @Column(name = "updated_by_user_id", nullable = false)
    private UUID updatedByUserId;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AssetMaintenance() { }

    AssetMaintenance(
            Asset asset,
            LocalDate maintenanceDate,
            String description,
            BigDecimal amount,
            Integer odometerKm,
            UUID actor,
            Instant at) {
        if (asset == null || maintenanceDate == null || description == null
                || actor == null || at == null) {
            throw invalid();
        }
        this.company = asset.getCompany();
        this.asset = asset;
        replace(maintenanceDate, description, amount, odometerKm, actor, at);
        this.createdByUserId = actor;
        this.createdAt = at;
    }

    void replace(
            LocalDate maintenanceDate,
            String description,
            BigDecimal amount,
            Integer odometerKm,
            UUID actor,
            Instant at) {
        if (maintenanceDate == null || description == null || actor == null || at == null) {
            throw invalid();
        }
        this.maintenanceDate = maintenanceDate;
        this.description = description;
        this.amount = amount;
        this.odometerKm = odometerKm;
        this.updatedByUserId = actor;
        this.updatedAt = at;
    }

    public UUID getId() { return id; }
    public Asset getAsset() { return asset; }
    public LocalDate getMaintenanceDate() { return maintenanceDate; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public Integer getOdometerKm() { return odometerKm; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public UUID getUpdatedByUserId() { return updatedByUserId; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Manutenção patrimonial inválida.");
    }
}
