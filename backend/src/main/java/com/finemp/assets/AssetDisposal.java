package com.finemp.assets;

import com.finemp.company.Company;
import com.finemp.finance.partner.BusinessPartner;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Fato datado de baixa/alienação de um bem (#783). Reverter marca, não apaga. */
@Entity
@Table(name = "asset_disposals")
public class AssetDisposal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false, updatable = false)
    private Asset asset;

    @Column(name = "disposal_date", nullable = false, updatable = false)
    private LocalDate disposalDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private AssetDisposalReason reason;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "buyer_partner_id", updatable = false)
    private BusinessPartner buyer;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by_user_id")
    private UUID reversedByUserId;

    @Version
    private long version;

    protected AssetDisposal() { }

    AssetDisposal(
            Asset asset,
            LocalDate disposalDate,
            AssetDisposalReason reason,
            BigDecimal amount,
            BusinessPartner buyer,
            UUID createdByUserId,
            Instant createdAt) {
        if (asset == null || disposalDate == null || reason == null || amount == null
                || createdByUserId == null || createdAt == null
                || disposalDate.isBefore(asset.getAcquisitionDate())
                || reason.hasConsideration() && amount.signum() <= 0
                || !reason.hasConsideration() && (amount.signum() != 0 || buyer != null)) {
            throw new IllegalArgumentException("Baixa patrimonial inválida.");
        }
        this.company = asset.getCompany();
        this.asset = asset;
        this.disposalDate = disposalDate;
        this.reason = reason;
        this.amount = amount;
        this.buyer = buyer;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
    }

    void reverse(UUID actor, Instant at) {
        if (reversedAt != null || actor == null || at == null) {
            throw new IllegalStateException("Baixa já revertida.");
        }
        this.reversedAt = at;
        this.reversedByUserId = actor;
    }

    public UUID getId() { return id; }
    public Asset getAsset() { return asset; }
    public LocalDate getDisposalDate() { return disposalDate; }
    public AssetDisposalReason getReason() { return reason; }
    public BigDecimal getAmount() { return amount; }
    public BusinessPartner getBuyer() { return buyer; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public Instant getReversedAt() { return reversedAt; }
    public UUID getReversedByUserId() { return reversedByUserId; }
    public long getVersion() { return version; }
}
