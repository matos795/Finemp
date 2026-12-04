package com.finemp.contracts;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * Taxa mensal persistida de um índice econômico (#804). Fonte reproduzível para
 * reajustes: o valor usado num cálculo continua disponível depois.
 */
@Entity
@Table(name = "economic_index_monthly_rates")
public class EconomicIndexMonthlyRate {

    /** Escala da coluna NUMERIC(12,6); valores mais precisos são recusados, nunca arredondados. */
    static final int SCALE = 6;
    private static final int INTEGER_DIGITS = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "index_type", nullable = false, length = 10, updatable = false)
    private EconomicIndexType type;

    @Column(name = "reference_month", nullable = false, updatable = false)
    private LocalDate referenceMonth;

    @Column(name = "rate_percent", nullable = false, precision = 12, scale = 6)
    private BigDecimal ratePercent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EconomicIndexRateOrigin origin;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected EconomicIndexMonthlyRate() {
    }

    EconomicIndexMonthlyRate(
            EconomicIndexType type,
            YearMonth month,
            BigDecimal ratePercent,
            EconomicIndexRateOrigin origin,
            Instant updatedAt) {
        if (type == null || month == null || origin == null || updatedAt == null) {
            throw new IllegalArgumentException("Taxa de índice inválida.");
        }
        this.type = type;
        this.referenceMonth = month.atDay(1);
        this.ratePercent = normalize(ratePercent);
        this.origin = origin;
        this.updatedAt = updatedAt;
    }

    /** Taxa na escala da coluna; recusa (não arredonda) mais casas ou mais dígitos inteiros. */
    static BigDecimal normalize(BigDecimal ratePercent) {
        if (ratePercent == null) throw new IllegalArgumentException("Taxa de índice inválida.");
        try {
            BigDecimal value = ratePercent.setScale(SCALE, RoundingMode.UNNECESSARY);
            if (value.precision() - value.scale() > INTEGER_DIGITS) {
                throw new IllegalArgumentException("Taxa de índice inválida.");
            }
            return value;
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Taxa de índice inválida.");
        }
    }

    public UUID getId() { return id; }
    public EconomicIndexType getType() { return type; }
    public YearMonth getMonth() { return YearMonth.from(referenceMonth); }
    public BigDecimal getRatePercent() { return ratePercent; }
    public EconomicIndexRateOrigin getOrigin() { return origin; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
