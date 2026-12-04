package com.finemp.closing;

import com.finemp.company.Company;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "closing_checklist_items")
public class ClosingChecklistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @Column(name = "competence_month", nullable = false, updatable = false)
    private LocalDate competenceMonth;

    @Column(nullable = false, length = 240)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ClosingChecklistStatus status;

    @Column(length = 160)
    private String responsible;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClosingChecklistItem() {
    }

    public ClosingChecklistItem(
            Company company,
            LocalDate competenceMonth,
            String title,
            String responsible,
            String notes) {

        if (company == null || competenceMonth == null || competenceMonth.getDayOfMonth() != 1) {
            throw new IllegalArgumentException("Competência do checklist inválida.");
        }
        this.company = company;
        this.competenceMonth = competenceMonth;
        replace(title, ClosingChecklistStatus.PENDING, responsible, notes);
    }

    public void replace(
            String title,
            ClosingChecklistStatus status,
            String responsible,
            String notes) {

        if (title == null || title.isBlank() || title.trim().length() > 240) {
            throw new IllegalArgumentException("Item do checklist inválido.");
        }
        if (status == null) {
            throw new IllegalArgumentException("Status do checklist inválido.");
        }
        if (responsible != null && responsible.trim().length() > 160) {
            throw new IllegalArgumentException("Responsável do checklist inválido.");
        }
        if (notes != null && notes.trim().length() > 5000) {
            throw new IllegalArgumentException("Observação do checklist inválida.");
        }

        this.title = title.trim();
        this.status = status;
        this.responsible = optional(responsible);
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
    public LocalDate getCompetenceMonth() { return competenceMonth; }
    public String getTitle() { return title; }
    public ClosingChecklistStatus getStatus() { return status; }
    public String getResponsible() { return responsible; }
    public String getNotes() { return notes; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private static String optional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
