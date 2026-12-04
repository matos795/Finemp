package com.finemp.finance.reporting;

import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Núcleo puro do ciclo financeiro: volumes, prazos e indicadores operacionais.
 *
 * <p>A janela é explícita para que consumidores diferentes possam preservar
 * seus contratos de período sem duplicar fórmulas. A posição em aberto usa
 * {@code to} como data-base, evitando misturar saldo atual com período histórico.
 */
public final class FinancialCycleCalculator {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final Set<OperationalDreLine> SALES = EnumSet.of(OperationalDreLine.REC);
    private static final Set<OperationalDreLine> PURCHASES = EnumSet.of(
            OperationalDreLine.CUS,
            OperationalDreLine.DCOM,
            OperationalDreLine.DADM,
            OperationalDreLine.OUT);

    private static final List<String> BAND_LABELS = List.of(
            "À vista",
            "1 a 30",
            "31 a 60",
            "61 a 90",
            "Acima de 90");

    private FinancialCycleCalculator() {
    }

    public static Result calculate(LocalDate from, LocalDate to, List<Item> items) {
        if (from == null || to == null || items == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Parâmetros do ciclo financeiro inválidos.");
        }

        long inclusiveDays = ChronoUnit.DAYS.between(from, to) + 1;
        if (inclusiveDays < 1 || inclusiveDays > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Janela do ciclo financeiro inválida.");
        }

        Side sales = side(
                items,
                from,
                to,
                (int) inclusiveDays,
                item -> item.direction() == FinancialDirection.INCOME && SALES.contains(item.dre()));

        Side purchases = side(
                items,
                from,
                to,
                (int) inclusiveDays,
                item -> item.direction() == FinancialDirection.EXPENSE
                        && item.activity() == CashActivity.OPERATING
                        && PURCHASES.contains(item.dre()));

        return new Result((int) inclusiveDays, sales, purchases);
    }

    private static Side side(
            List<Item> items,
            LocalDate from,
            LocalDate to,
            int days,
            Predicate<Item> filter) {
        BigDecimal volume = BigDecimal.ZERO;
        BigDecimal grantedWeighted = BigDecimal.ZERO;
        BigDecimal realWeight = BigDecimal.ZERO;
        BigDecimal realWeighted = BigDecimal.ZERO;
        BigDecimal delayWeighted = BigDecimal.ZERO;
        BigDecimal onTimeWeight = BigDecimal.ZERO;
        BigDecimal interest = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal sight = BigDecimal.ZERO;

        long emittedTitles = 0;
        long settledTitles = 0;
        long anticipatedTitles = 0;
        BigDecimal anticipatedAmount = BigDecimal.ZERO;
        BigDecimal anticipatedWeightedDays = BigDecimal.ZERO;

        BigDecimal openAmount = BigDecimal.ZERO;
        BigDecimal overdueAmount = BigDecimal.ZERO;
        BigDecimal overdueWeightedDays = BigDecimal.ZERO;

        var bandAmounts = new BigDecimal[] {
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        };
        var bandTitles = new long[5];
        Map<UUID, PartnerAccumulator> partners = new HashMap<>();

        for (Item item : items) {
            Objects.requireNonNull(item, "item");
            if (!filter.test(item)) continue;

            PartnerAccumulator partner = partners.computeIfAbsent(
                    item.partnerId(),
                    ignored -> new PartnerAccumulator(item.partnerId(), item.partnerName()));

            if (!item.documentDate().isBefore(from) && !item.documentDate().isAfter(to)) {
                long grantedDays = ChronoUnit.DAYS.between(item.documentDate(), item.dueDate());
                volume = volume.add(item.nominal());
                emittedTitles++;
                grantedWeighted = grantedWeighted.add(item.nominal().multiply(
                        BigDecimal.valueOf(grantedDays),
                        MC));

                partner.volume = partner.volume.add(item.nominal());
                partner.grantedWeight = partner.grantedWeight.add(item.nominal());
                partner.grantedWeighted = partner.grantedWeighted.add(
                        item.nominal().multiply(BigDecimal.valueOf(grantedDays), MC));

                if (grantedDays <= 0) {
                    sight = sight.add(item.nominal());
                }

                int band = bandIndex(grantedDays);
                bandAmounts[band] = bandAmounts[band].add(item.nominal());
                bandTitles[band]++;
            }

            if (item.paymentDate() != null
                    && !item.paymentDate().isBefore(from)
                    && !item.paymentDate().isAfter(to)) {
                BigDecimal effective = item.actualPaid() != null ? item.actualPaid() : item.nominal();
                long realDays = ChronoUnit.DAYS.between(item.documentDate(), item.paymentDate());
                long delayDays = Math.max(0, ChronoUnit.DAYS.between(item.dueDate(), item.paymentDate()));

                settledTitles++;
                realWeight = realWeight.add(effective);
                realWeighted = realWeighted.add(effective.multiply(
                        BigDecimal.valueOf(realDays),
                        MC));
                delayWeighted = delayWeighted.add(effective.multiply(
                        BigDecimal.valueOf(delayDays),
                        MC));

                partner.realWeight = partner.realWeight.add(effective);
                partner.realWeighted = partner.realWeighted.add(
                        effective.multiply(BigDecimal.valueOf(realDays), MC));
                partner.delayWeighted = partner.delayWeighted.add(
                        effective.multiply(BigDecimal.valueOf(delayDays), MC));

                if (!item.paymentDate().isAfter(item.dueDate())) {
                    onTimeWeight = onTimeWeight.add(effective);
                }

                BigDecimal difference = effective.subtract(item.nominal());
                if (difference.signum() > 0) {
                    interest = interest.add(difference);
                } else if (difference.signum() < 0) {
                    discount = discount.add(difference.negate());
                }

                long advanceDays = ChronoUnit.DAYS.between(item.paymentDate(), item.dueDate());
                if (advanceDays > 2) {
                    anticipatedTitles++;
                    anticipatedAmount = anticipatedAmount.add(effective);
                    anticipatedWeightedDays = anticipatedWeightedDays.add(
                            effective.multiply(BigDecimal.valueOf(advanceDays), MC));
                }
            }

            boolean existedAtBase = !item.documentDate().isAfter(to);
            boolean openAtBase = existedAtBase
                    && (item.paymentDate() == null || item.paymentDate().isAfter(to));
            if (openAtBase) {
                openAmount = openAmount.add(item.nominal());
                if (item.dueDate().isBefore(to)) {
                    long overdueDays = ChronoUnit.DAYS.between(item.dueDate(), to);
                    overdueAmount = overdueAmount.add(item.nominal());
                    overdueWeightedDays = overdueWeightedDays.add(
                            item.nominal().multiply(BigDecimal.valueOf(overdueDays), MC));
                    partner.overdueOpen = partner.overdueOpen.add(item.nominal());
                }
            }
        }

        BigDecimal daily = volume.divide(BigDecimal.valueOf(days), MC);
        BigDecimal grantedDays = divideOrNull(grantedWeighted, volume);
        BigDecimal realDays = divideOrNull(realWeighted, realWeight);
        BigDecimal averageDelayDays = divideOrNull(delayWeighted, realWeight);
        BigDecimal onTimePercent = divideOrNull(onTimeWeight, realWeight);
        BigDecimal openDelayDays = divideOrNull(overdueWeightedDays, overdueAmount);
        BigDecimal balanceTermDays = daily.signum() > 0 ? openAmount.divide(daily, MC) : null;

        var bands = new ArrayList<Band>(5);
        for (int index = 0; index < BAND_LABELS.size(); index++) {
            bands.add(new Band(BAND_LABELS.get(index), bandTitles[index], bandAmounts[index]));
        }

        var partnerRows = partners.values().stream()
                .map(PartnerAccumulator::toResult)
                .sorted(Comparator
                        .comparing(Partner::rankingAmount)
                        .reversed()
                        .thenComparing(row -> row.partnerName() == null ? "" : row.partnerName())
                        .thenComparing(row -> row.partnerId() == null ? "" : row.partnerId().toString()))
                .toList();

        Advance anticipated = new Advance(
                anticipatedTitles,
                anticipatedAmount,
                divideOrNull(anticipatedWeightedDays, anticipatedAmount));

        return new Side(
                emittedTitles,
                settledTitles,
                daily,
                grantedDays,
                realDays,
                averageDelayDays,
                onTimePercent,
                interest,
                discount,
                sight,
                anticipated,
                openAmount,
                overdueAmount,
                openDelayDays,
                balanceTermDays,
                List.copyOf(bands),
                partnerRows);
    }

    private static int bandIndex(long grantedDays) {
        if (grantedDays <= 0) return 0;
        if (grantedDays <= 30) return 1;
        if (grantedDays <= 60) return 2;
        if (grantedDays <= 90) return 3;
        return 4;
    }

    private static BigDecimal divideOrNull(BigDecimal numerator, BigDecimal denominator) {
        return denominator.signum() > 0 ? numerator.divide(denominator, MC) : null;
    }

    public record Item(
            FinancialDirection direction,
            BigDecimal nominal,
            LocalDate documentDate,
            LocalDate dueDate,
            LocalDate paymentDate,
            BigDecimal actualPaid,
            CashActivity activity,
            OperationalDreLine dre,
            UUID partnerId,
            String partnerName) {

        public Item(
                FinancialDirection direction,
                BigDecimal nominal,
                LocalDate documentDate,
                LocalDate dueDate,
                LocalDate paymentDate,
                BigDecimal actualPaid,
                CashActivity activity,
                OperationalDreLine dre) {
            this(
                    direction,
                    nominal,
                    documentDate,
                    dueDate,
                    paymentDate,
                    actualPaid,
                    activity,
                    dre,
                    null,
                    null);
        }

        public Item {
            Objects.requireNonNull(direction);
            Objects.requireNonNull(nominal);
            Objects.requireNonNull(documentDate);
            Objects.requireNonNull(dueDate);
            Objects.requireNonNull(activity);
            Objects.requireNonNull(dre);
        }
    }

    public record Advance(long titles, BigDecimal amount, BigDecimal averageDays) {
    }

    public record Band(String label, long titles, BigDecimal amount) {
    }

    public record Partner(
            UUID partnerId,
            String partnerName,
            BigDecimal volume,
            BigDecimal grantedDays,
            BigDecimal realDays,
            BigDecimal averageDelayDays,
            BigDecimal overdueOpen) {
        BigDecimal rankingAmount() {
            return volume.add(overdueOpen);
        }
    }

    public record Side(
            long emittedTitles,
            long settledTitles,
            BigDecimal daily,
            BigDecimal grantedDays,
            BigDecimal realDays,
            BigDecimal averageDelayDays,
            BigDecimal onTimePercent,
            BigDecimal interestAmount,
            BigDecimal discountAmount,
            BigDecimal sightAmount,
            Advance anticipated,
            BigDecimal openAmount,
            BigDecimal overdueAmount,
            BigDecimal openDelayDays,
            BigDecimal balanceTermDays,
            List<Band> bands,
            List<Partner> partners) {
        public BigDecimal preferredDays() {
            return realDays != null ? realDays : grantedDays;
        }
    }

    public record Result(int days, Side sales, Side purchases) {
    }

    private static final class PartnerAccumulator {
        private final UUID partnerId;
        private final String partnerName;
        private BigDecimal volume = BigDecimal.ZERO;
        private BigDecimal grantedWeight = BigDecimal.ZERO;
        private BigDecimal grantedWeighted = BigDecimal.ZERO;
        private BigDecimal realWeight = BigDecimal.ZERO;
        private BigDecimal realWeighted = BigDecimal.ZERO;
        private BigDecimal delayWeighted = BigDecimal.ZERO;
        private BigDecimal overdueOpen = BigDecimal.ZERO;

        private PartnerAccumulator(UUID partnerId, String partnerName) {
            this.partnerId = partnerId;
            this.partnerName = partnerName;
        }

        private Partner toResult() {
            return new Partner(
                    partnerId,
                    partnerName,
                    volume,
                    divideOrNull(grantedWeighted, grantedWeight),
                    divideOrNull(realWeighted, realWeight),
                    divideOrNull(delayWeighted, realWeight),
                    overdueOpen);
        }
    }
}
