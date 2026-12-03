package com.finemp.finance.reporting;

import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * #732 — Necessidade de capital de giro (modelo Fleuriet), reproduzindo {@code ncgEm}, {@code ncgResumo} e
 * {@code cicloPeriodo} da referência executável. Puro: não acessa banco nem relógio.
 *
 * <p>Classificação derivada da categoria (atividade de caixa + linha DRE, já com herança do grupo), sem
 * mapeamento extra:
 * <ul>
 *   <li>receita em aberto, operacional, DRE ≠ NAO/RFIN → contas a receber;</li>
 *   <li>despesa de financiamento não paga → dívida CP (vencimento até d+365) ou LP;</li>
 *   <li>despesa operacional em aberto: DPES → pessoal; DED/DTRI/IR → impostos; CUS/DCOM/DADM → fornecedores;
 *       demais → outros. Investimento não entra.</li>
 * </ul>
 */
public final class WorkingCapitalNeedCalculator {

    public static final Set<Integer> BASE_MONTHS = Set.of(1, 3, 6, 12);
    public static final String DEBT_UNAVAILABLE = "DEBT_AGREEMENTS_WITHOUT_PAYMENT_STATUS";
    private static final MathContext MC = MathContext.DECIMAL128;
    private static final Set<OperationalDreLine> SALES = EnumSet.of(OperationalDreLine.REC);
    private static final Set<OperationalDreLine> PURCHASES = EnumSet.of(
            OperationalDreLine.CUS, OperationalDreLine.DCOM, OperationalDreLine.DADM, OperationalDreLine.OUT);
    private static final Set<OperationalDreLine> TAXES = EnumSet.of(
            OperationalDreLine.DED, OperationalDreLine.DTRI, OperationalDreLine.IR);
    private static final Set<OperationalDreLine> SUPPLIERS = EnumSet.of(
            OperationalDreLine.CUS, OperationalDreLine.DCOM, OperationalDreLine.DADM);
    private static final int[] LEVER_DAYS = {5, 10, 15};

    private WorkingCapitalNeedCalculator() {
    }

    public static Result calculate(
            LocalDate asOf,
            int baseMonths,
            BigDecimal cash,
            List<Item> items,
            Integer configuredInventoryDays,
            BigDecimal informedInventory,
            boolean debtAgreementsWithoutPaymentStatus) {
        if (asOf == null || cash == null || items == null || !BASE_MONTHS.contains(baseMonths)) {
            throw new IllegalArgumentException("Parâmetros do capital de giro inválidos.");
        }

        // ---- balanço operacional na data (ncgEm) ----
        LocalDate limit = asOf.plusDays(365);
        BigDecimal receivables = BigDecimal.ZERO, overdue = BigDecimal.ZERO;
        BigDecimal suppliers = BigDecimal.ZERO, payroll = BigDecimal.ZERO, taxes = BigDecimal.ZERO, others = BigDecimal.ZERO;
        BigDecimal shortTerm = BigDecimal.ZERO, longTerm = BigDecimal.ZERO;
        for (Item item : items) {
            boolean financing = item.activity() == CashActivity.FINANCING;
            if (financing && item.direction() == FinancialDirection.EXPENSE) {
                LocalDate start = earliest(item.entryDate(), item.documentDate(), item.dueDate());
                if (start.isAfter(asOf) || paidBy(item, asOf)) continue;
                if (!item.dueDate().isAfter(limit)) shortTerm = shortTerm.add(item.nominal());
                else longTerm = longTerm.add(item.nominal());
                continue;
            }
            if (item.documentDate().isAfter(asOf) || paidBy(item, asOf)) continue;
            var dre = item.dre();
            if (item.direction() == FinancialDirection.INCOME) {
                if (!financing && item.activity() == CashActivity.OPERATING
                        && dre != OperationalDreLine.NAO && dre != OperationalDreLine.RFIN) {
                    receivables = receivables.add(item.nominal());
                    if (item.dueDate().isBefore(asOf)) overdue = overdue.add(item.nominal());
                }
                continue;
            }
            if (item.activity() != CashActivity.OPERATING) continue;
            if (dre == OperationalDreLine.DPES) payroll = payroll.add(item.nominal());
            else if (TAXES.contains(dre)) taxes = taxes.add(item.nominal());
            else if (SUPPLIERS.contains(dre)) suppliers = suppliers.add(item.nominal());
            else others = others.add(item.nominal());
        }

        // ---- prazos e volumes da janela (cicloPeriodo) ----
        int days = baseMonths * 30;
        LocalDate from = asOf.minusDays(days - 1L);
        // ehVenda da referência filtra só pela linha DRE (REC); ehCompra também exige atividade operacional.
        Side sales = side(items, from, asOf, days, item -> item.direction() == FinancialDirection.INCOME && SALES.contains(item.dre()));
        Side purchases = side(items, from, asOf, days, item -> item.direction() == FinancialDirection.EXPENSE
                && item.activity() == CashActivity.OPERATING && PURCHASES.contains(item.dre()));
        BigDecimal pmr = sales.realDays() != null ? sales.realDays() : sales.grantedDays();
        BigDecimal pmp = purchases.realDays() != null ? purchases.realDays() : purchases.grantedDays();
        int pme = configuredInventoryDays == null ? 0 : configuredInventoryDays;
        BigDecimal pmeValue = BigDecimal.valueOf(pme);
        BigDecimal financialCycle = pmr != null && pmp != null ? pmeValue.add(pmr).subtract(pmp) : null;
        BigDecimal cycleNeed = pmr != null && pmp != null
                ? sales.daily().multiply(pmr, MC).add(purchases.daily().multiply(pmeValue, MC)).subtract(purchases.daily().multiply(pmp, MC))
                : null;

        // ---- estoque ----
        InventorySource source;
        BigDecimal inventory;
        if (informedInventory != null && informedInventory.signum() > 0) {
            source = InventorySource.INFORMED;
            inventory = informedInventory;
        } else if (pme > 0) {
            source = InventorySource.ESTIMATED;
            inventory = purchases.daily().multiply(pmeValue, MC);
        } else {
            source = InventorySource.NONE;
            inventory = BigDecimal.ZERO;
        }

        BigDecimal assets = receivables.add(inventory);
        BigDecimal liabilities = suppliers.add(payroll).add(taxes).add(others);
        BigDecimal need = assets.subtract(liabilities);

        BigDecimal treasury = null, permanent = null;
        Integer type = null;
        String unavailable = null;
        if (debtAgreementsWithoutPaymentStatus) {
            unavailable = DEBT_UNAVAILABLE;
        } else {
            treasury = cash.subtract(shortTerm);
            permanent = need.add(treasury);
            type = fleurietType(need, treasury);
        }

        BigDecimal salesDays = sales.daily().signum() > 0 ? need.divide(sales.daily(), MC) : null;
        // percentual do faturamento anual (fmtPct da referência: ×100, uma casa)
        BigDecimal revenueShare = sales.daily().signum() > 0
                ? need.multiply(BigDecimal.valueOf(100)).divide(sales.daily().multiply(BigDecimal.valueOf(360)), MC) : null;

        var levers = new java.util.ArrayList<Lever>();
        for (int d : LEVER_DAYS) {
            var dd = BigDecimal.valueOf(d);
            BigDecimal stockLever = pme > 0 && inventory.signum() != 0
                    ? money(inventory.divide(pmeValue, MC).multiply(dd, MC)) : null;
            levers.add(new Lever(d, money(sales.daily().multiply(dd, MC)), money(purchases.daily().multiply(dd, MC)), stockLever));
        }

        return new Result(
                asOf, baseMonths, from,
                money(cash), money(receivables), money(overdue), money(inventory), source, money(assets),
                money(suppliers), money(payroll), money(taxes), money(others), money(liabilities), money(need),
                money(shortTerm), money(longTerm),
                treasury == null ? null : money(treasury), permanent == null ? null : money(permanent), type, unavailable,
                money(sales.daily()), money(purchases.daily()),
                daysScale(pmr), daysScale(pmp), configuredInventoryDays, daysScale(financialCycle),
                cycleNeed == null ? null : money(cycleNeed), daysScale(salesDays),
                revenueShare == null ? null : revenueShare.setScale(1, RoundingMode.HALF_UP),
                List.copyOf(levers));
    }

    /** Tabela da referência: CDG = NCG + T. */
    static int fleurietType(BigDecimal need, BigDecimal treasury) {
        BigDecimal permanent = need.add(treasury);
        if (permanent.signum() >= 0) {
            if (need.signum() < 0) return 1;
            return treasury.signum() >= 0 ? 2 : 3;
        }
        if (need.signum() >= 0) return 4;
        return treasury.signum() < 0 ? 5 : 6;
    }

    private static Side side(List<Item> items, LocalDate from, LocalDate to, int days, Predicate<Item> filter) {
        BigDecimal volume = BigDecimal.ZERO, grantedWeighted = BigDecimal.ZERO;
        BigDecimal realWeight = BigDecimal.ZERO, realWeighted = BigDecimal.ZERO;
        for (Item item : items) {
            if (!filter.test(item)) continue;
            if (!item.documentDate().isBefore(from) && !item.documentDate().isAfter(to)) {
                volume = volume.add(item.nominal());
                grantedWeighted = grantedWeighted.add(item.nominal().multiply(
                        BigDecimal.valueOf(ChronoUnit.DAYS.between(item.documentDate(), item.dueDate())), MC));
            }
            if (item.paymentDate() != null && !item.paymentDate().isBefore(from) && !item.paymentDate().isAfter(to)) {
                BigDecimal effective = item.actualPaid() != null ? item.actualPaid() : item.nominal();
                realWeight = realWeight.add(effective);
                realWeighted = realWeighted.add(effective.multiply(
                        BigDecimal.valueOf(ChronoUnit.DAYS.between(item.documentDate(), item.paymentDate())), MC));
            }
        }
        return new Side(
                volume.divide(BigDecimal.valueOf(days), MC),
                volume.signum() > 0 ? grantedWeighted.divide(volume, MC) : null,
                realWeight.signum() > 0 ? realWeighted.divide(realWeight, MC) : null);
    }

    private static boolean paidBy(Item item, LocalDate asOf) {
        return item.paymentDate() != null && !item.paymentDate().isAfter(asOf);
    }

    private static LocalDate earliest(LocalDate... dates) {
        LocalDate min = null;
        for (LocalDate date : dates) {
            if (date != null && (min == null || date.isBefore(min))) min = date;
        }
        return min;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal daysScale(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private record Side(BigDecimal daily, BigDecimal grantedDays, BigDecimal realDays) {
    }

    public enum InventorySource { INFORMED, ESTIMATED, NONE }

    public record Item(
            FinancialDirection direction,
            BigDecimal nominal,
            LocalDate documentDate,
            LocalDate entryDate,
            LocalDate dueDate,
            LocalDate paymentDate,
            BigDecimal actualPaid,
            CashActivity activity,
            OperationalDreLine dre) {
    }

    public record Lever(int days, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivables, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payables, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventory) {
    }

    public record Result(
            LocalDate asOf,
            int baseMonths,
            LocalDate windowFrom,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cash,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivables,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal overdueReceivables,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventory,
            InventorySource inventorySource,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal operatingAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal suppliers,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payroll,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal taxes,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal otherOperating,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal operatingLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal workingCapitalNeed,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal shortTermFinancing,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal longTermFinancing,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal treasuryBalance,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal permanentWorkingCapital,
            Integer fleurietType,
            String unavailableReason,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal dailySales,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal dailyPurchases,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesDays,
            Integer inventoryDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal financialCycleDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cycleWorkingCapital,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal salesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal annualRevenuePercent,
            List<Lever> levers) {
    }
}
