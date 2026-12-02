package com.finemp.contracts;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Ocorrência de cobrança (#383): fato histórico gerado a partir de um contrato numa competência.
 * Valor, vencimento e descrição ficam congelados na geração; edições posteriores do contrato não
 * reescrevem ocorrências já geradas. A gravação é feita pelo repositório com ON CONFLICT DO NOTHING.
 */
@Entity
@Table(name = "billing_occurrences")
public class BillingOccurrence {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_id", nullable = false, updatable = false)
    private Contract contract;

    @Column(nullable = false, updatable = false)
    private LocalDate competence;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private ContractDirection direction;

    @Column(nullable = false, updatable = false, length = 255)
    private String description;

    @Column(name = "billing_period_months", nullable = false, updatable = false)
    private int billingPeriodMonths;

    @Column(name = "contract_version", nullable = false, updatable = false)
    private long contractVersion;

    @Column(nullable = false, updatable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BillingOccurrence() { }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public Contract getContract() { return contract; }
    public LocalDate getCompetence() { return competence; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getAmount() { return amount; }
    public ContractDirection getDirection() { return direction; }
    public String getDescription() { return description; }
    public int getBillingPeriodMonths() { return billingPeriodMonths; }
    public long getContractVersion() { return contractVersion; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
