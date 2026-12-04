package com.finemp.finance.reporting;

import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Núcleo puro do ciclo financeiro: volumes diários e prazos ponderados.
 *
 * <p>A janela é explícita para que consumidores diferentes possam preservar
 * seus contratos de período sem duplicar as fórmulas.
 */
public final class FinancialCycleCalculator {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final Set<OperationalDreLine> SALES = EnumSet.of(OperationalDreLine.REC);
    private static final Set<OperationalDreLine> PURCHASES = EnumSet.of(
            OperationalDreLine.CUS,
            OperationalDreLine.DCOM,
            OperationalDreLine.DADM,
            OperationalDreLine.OUT);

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
        long emittedTitles = 0;
        long settledTitles = 0;

        for (Item item : items) {
            Objects.requireNonNull(item, "item");
            if (!filter.test(item)) continue;

            if (!item.documentDate().isBefore(from) && !item.documentDate().isAfter(to)) {
                volume = volume.add(item.nominal());
                emittedTitles++;
                grantedWeighted = grantedWeighted.add(item.nominal().multiply(
                        BigDecimal.valueOf(ChronoUnit.DAYS.between(item.documentDate(), item.dueDate())),
                        MC));
            }

            if (item.paymentDate() != null
                    && !item.paymentDate().isBefore(from)
                    && !item.paymentDate().isAfter(to)) {
                BigDecimal effective = item.actualPaid() != null ? item.actualPaid() : item.nominal();
                settledTitles++;
                realWeight = realWeight.add(effective);
                realWeighted = realWeighted.add(effective.multiply(
                        BigDecimal.valueOf(ChronoUnit.DAYS.between(item.documentDate(), item.paymentDate())),
                        MC));
            }
        }

        return new Side(
                emittedTitles,
                settledTitles,
                volume.divide(BigDecimal.valueOf(days), MC),
                volume.signum() > 0 ? grantedWeighted.divide(volume, MC) : null,
                realWeight.signum() > 0 ? realWeighted.divide(realWeight, MC) : null);
    }

    public record Item(
            FinancialDirection direction,
            BigDecimal nominal,
            LocalDate documentDate,
            LocalDate dueDate,
            LocalDate paymentDate,
            BigDecimal actualPaid,
            CashActivity activity,
            OperationalDreLine dre) {
        public Item {
            Objects.requireNonNull(direction);
            Objects.requireNonNull(nominal);
            Objects.requireNonNull(documentDate);
            Objects.requireNonNull(dueDate);
            Objects.requireNonNull(activity);
            Objects.requireNonNull(dre);
        }
    }

    public record Side(
            long emittedTitles,
            long settledTitles,
            BigDecimal daily,
            BigDecimal grantedDays,
            BigDecimal realDays) {
        public BigDecimal preferredDays() {
            return realDays != null ? realDays : grantedDays;
        }
    }

    public record Result(int days, Side sales, Side purchases) {
    }
}
