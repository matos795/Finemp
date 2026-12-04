package com.finemp.success;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "client_success_actions")
public class ClientSuccessAction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decision_id")
    private ClosingDecision decision;

    @Column(nullable = false, length = 240)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 160)
    private String responsible;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ClientSuccessActionStatus status;

    @Column(name = "start_on")
    private LocalDate startOn;

    @Column(name = "due_on")
    private LocalDate dueOn;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClientSuccessAction() {
    }

    public ClientSuccessAction(
            Company company,
            String title,
            String description,
            String responsible,
            LocalDate startOn,
            LocalDate dueOn,
            String notes,
            Instant now) {

        if (company == null) throw new IllegalArgumentException("Empresa da ação inválida.");
        this.company = company;
        replace(
                title,
                description,
                responsible,
                ClientSuccessActionStatus.OPEN,
                startOn,
                dueOn,
                notes,
                now);
    }

    public void replace(
            String title,
            String description,
            String responsible,
            ClientSuccessActionStatus status,
            LocalDate startOn,
            LocalDate dueOn,
            String notes,
            Instant now) {

        if (title == null || title.isBlank() || title.trim().length() > 240) {
            throw new IllegalArgumentException("Título da ação inválido.");
        }
        if (responsible == null || responsible.isBlank() || responsible.trim().length() > 160) {
            throw new IllegalArgumentException("Responsável da ação inválido.");
        }
        if (status == null || now == null) {
            throw new IllegalArgumentException("Status da ação inválido.");
        }
        if (description != null && description.trim().length() > 5000) {
            throw new IllegalArgumentException("Descrição da ação inválida.");
        }
        if (notes != null && notes.trim().length() > 5000) {
            throw new IllegalArgumentException("Observação da ação inválida.");
        }
        if (startOn != null && dueOn != null && dueOn.isBefore(startOn)) {
            throw new IllegalArgumentException("Prazo da ação inválido.");
        }

        this.title = title.trim();
        this.description = optional(description);
        this.responsible = responsible.trim();
        this.status = status;
        this.startOn = startOn;
        this.dueOn = dueOn;
        this.notes = optional(notes);

        if (status == ClientSuccessActionStatus.DONE) {
            if (completedAt == null) completedAt = now;
        } else {
            completedAt = null;
        }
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

    public void linkDecision(ClosingDecision decision) {
        if (decision != null && !decision.getCompany().getId().equals(company.getId())) {
            throw new IllegalArgumentException("Decisão da ação pertence a outra empresa.");
        }
        this.decision = decision;
    }

    public UUID getId() { return id; }
    public Company getCompany() { return company; }
    public ClosingDecision getDecision() { return decision; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getResponsible() { return responsible; }
    public ClientSuccessActionStatus getStatus() { return status; }
    public LocalDate getStartOn() { return startOn; }
    public LocalDate getDueOn() { return dueOn; }
    public Instant getCompletedAt() { return completedAt; }
    public String getNotes() { return notes; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private static String optional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
