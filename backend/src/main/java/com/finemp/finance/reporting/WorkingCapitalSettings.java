package com.finemp.finance.reporting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

/** #697 — PME e estoque informado da Company, como {@code E.pme} e {@code E.ncgCfg.estoque} da referência. */
@Entity
@Table(name = "financial_working_capital_settings")
public class WorkingCapitalSettings {

    @Id
    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "inventory_days")
    private Integer inventoryDays;

    @Column(name = "informed_inventory_amount", precision = 18, scale = 2)
    private BigDecimal informedInventoryAmount;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected WorkingCapitalSettings() {
    }

    WorkingCapitalSettings(UUID companyId, Integer inventoryDays, BigDecimal informedInventoryAmount) {
        this.companyId = companyId;
        this.inventoryDays = inventoryDays;
        this.informedInventoryAmount = informedInventoryAmount;
    }

    void replace(Integer inventoryDays, BigDecimal informedInventoryAmount) {
        this.inventoryDays = inventoryDays;
        this.informedInventoryAmount = informedInventoryAmount;
    }

    public UUID getCompanyId() { return companyId; }
    public Integer getInventoryDays() { return inventoryDays; }
    public BigDecimal getInformedInventoryAmount() { return informedInventoryAmount; }
    public Long getVersion() { return version; }
}
