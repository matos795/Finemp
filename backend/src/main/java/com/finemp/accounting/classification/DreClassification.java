package com.finemp.accounting.classification;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "dre_classifications", uniqueConstraints = {
        @UniqueConstraint(name = "uk_dre_classifications_levels", columnNames = {
                "dre_classification",
                "dre_open_classification",
                "ebitda_classification"
        })
})
public class DreClassification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "dre_classification", nullable = false)
    private String dreClassification;

    @Column(name = "dre_open_classification", nullable = false)
    private String dreOpenClassification;

    @Column(name = "ebitda_classification", nullable = false)
    private String ebitdaClassification;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "system_seed", nullable = false, updatable = false)
    private boolean systemSeed;

    @Version
    private long version;

    protected DreClassification() {
    }

    public DreClassification(
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification) {
        this(dreClassification, dreOpenClassification, ebitdaClassification, false);
    }

    public DreClassification(
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification,
            boolean systemSeed) {
        this.systemSeed = systemSeed;
        replace(dreClassification, dreOpenClassification, ebitdaClassification);
        this.active = true;
    }

    public void replace(String dreClassification, String dreOpenClassification, String ebitdaClassification) {
        this.dreClassification = dreClassification;
        this.dreOpenClassification = dreOpenClassification;
        this.ebitdaClassification = ebitdaClassification;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public UUID getId() { return id; }
    public String getDreClassification() { return dreClassification; }
    public String getDreOpenClassification() { return dreOpenClassification; }
    public String getEbitdaClassification() { return ebitdaClassification; }
    public boolean isActive() { return active; }
    public boolean isSystemSeed() { return systemSeed; }
    public long getVersion() { return version; }
}
