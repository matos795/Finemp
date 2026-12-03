package com.finemp.inventory;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_products")
public class InventoryProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @Column(length = 40)
    private String sku;

    @Column(nullable = false, length = 150)
    private String description;

    @Column(nullable = false, length = 10)
    private String unit;

    @Column(name = "sale_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal salePrice;

    @Column(name = "minimum_quantity", nullable = false, precision = 19, scale = 3)
    private BigDecimal minimumQuantity;

    @Column(length = 10)
    private String ncm;

    @Column(length = 14)
    private String ean;

    @Column(nullable = false)
    private boolean active;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryProduct() {
    }

    public InventoryProduct(Company company, InventoryProductValues values) {
        if (company == null || values == null) throw invalid();
        this.company = company;
        this.active = true;
        replace(values);
    }

    public void replace(InventoryProductValues values) {
        if (values == null) throw invalid();
        this.sku = values.sku();
        this.description = values.description();
        this.unit = values.unit();
        this.salePrice = values.salePrice();
        this.minimumQuantity = values.minimumQuantity();
        this.ncm = values.ncm();
        this.ean = values.ean();
    }

    public void deactivate() {
        this.active = false;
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
    public String getSku() { return sku; }
    public String getDescription() { return description; }
    public String getUnit() { return unit; }
    public BigDecimal getSalePrice() { return salePrice; }
    public BigDecimal getMinimumQuantity() { return minimumQuantity; }
    public String getNcm() { return ncm; }
    public String getEan() { return ean; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Produto de estoque inválido.");
    }
}
