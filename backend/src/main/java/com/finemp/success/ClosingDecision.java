package com.finemp.success;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "closing_decisions")
public class ClosingDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @Column(name = "decision_on", nullable = false)
    private LocalDate decisionOn;

    @Column(nullable = false, length = 500)
    private String objective;

    @Column(length = 160)
    private String responsible;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ClosingDecisionStatus status;

    @Column(name = "start_on")
    private LocalDate startOn;

    @Column(name = "end_on")
    private LocalDate endOn;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClosingDecision() {
    }

    public ClosingDecision(
            Company company,
            LocalDate decisionOn,
            String objective,
            String responsible,
            LocalDate startOn,
            LocalDate endOn,
            String notes) {
        if (company == null) throw new IllegalArgumentException("Empresa da decisão inválida.");
        this.company = company;
        replace(decisionOn, objective, responsible, ClosingDecisionStatus.OPEN, startOn, endOn, notes);
    }

    public void replace(
            LocalDate decisionOn,
            String objective,
            String responsible,
            ClosingDecisionStatus status,
            LocalDate startOn,
            LocalDate endOn,
            String notes) {
        if (decisionOn == null) throw new IllegalArgumentException("Data da decisão inválida.");
        if (objective == null || objective.isBlank() || objective.trim().length() > 500) {
            throw new IllegalArgumentException("Objetivo da decisão inválido.");
        }
        if (responsible != null && responsible.trim().length() > 160) {
            throw new IllegalArgumentException("Responsável da decisão inválido.");
        }
        if (status == null) throw new IllegalArgumentException("Status da decisão inválido.");
        if (notes != null && notes.trim().length() > 5000) {
            throw new IllegalArgumentException("Observação da decisão inválida.");
        }
        if (startOn != null && endOn != null && endOn.isBefore(startOn)) {
            throw new IllegalArgumentException("Período da decisão inválido.");
        }

        this.decisionOn = decisionOn;
        this.objective = objective.trim();
        this.responsible = optional(responsible);
        this.status = status;
        this.startOn = startOn;
        this.endOn = endOn;
        this.notes = optional(notes);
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
    public LocalDate getDecisionOn() { return decisionOn; }
    public String getObjective() { return objective; }
    public String getResponsible() { return responsible; }
    public ClosingDecisionStatus getStatus() { return status; }
    public LocalDate getStartOn() { return startOn; }
    public LocalDate getEndOn() { return endOn; }
    public String getNotes() { return notes; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private static String optional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
