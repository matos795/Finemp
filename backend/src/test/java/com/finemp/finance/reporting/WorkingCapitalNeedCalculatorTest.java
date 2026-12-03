package com.finemp.finance.reporting;

import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import com.finemp.finance.reporting.WorkingCapitalNeedCalculator.InventorySource;
import com.finemp.finance.reporting.WorkingCapitalNeedCalculator.Item;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.finemp.finance.category.CashActivity.*;
import static com.finemp.finance.category.FinancialDirection.*;
import static com.finemp.finance.category.OperationalDreLine.*;
import static org.assertj.core.api.Assertions.*;

/** #732 — NCG/Fleuriet exatamente como {@code ncgEm}/{@code ncgResumo}/{@code cicloPeriodo} da referência. */
class WorkingCapitalNeedCalculatorTest {

    static final LocalDate AS_OF = LocalDate.of(2026, 3, 31);

    @Test
    void reproducesTheReferenceBalanceSheetCycleAndLevers() {
        var r = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, new BigDecimal("10000.00"), scenario(), 20, null, false);

        assertThat(r.windowFrom()).isEqualTo(LocalDate.of(2026, 3, 2));
        assertThat(r.receivables()).isEqualByComparingTo("3600.00");
        assertThat(r.overdueReceivables()).isEqualByComparingTo("600.00");
        assertThat(r.inventory()).isEqualByComparingTo("1000.00");
        assertThat(r.inventorySource()).isEqualTo(InventorySource.ESTIMATED);
        assertThat(r.operatingAssets()).isEqualByComparingTo("4600.00");
        assertThat(r.suppliers()).isEqualByComparingTo("1200.00");
        assertThat(r.payroll()).isEqualByComparingTo("1050.00");
        assertThat(r.taxes()).isEqualByComparingTo("400.00");
        assertThat(r.otherOperating()).isEqualByComparingTo("150.00");
        assertThat(r.operatingLiabilities()).isEqualByComparingTo("2800.00");
        assertThat(r.workingCapitalNeed()).isEqualByComparingTo("1800.00");
        assertThat(r.cash()).isEqualByComparingTo("10000.00");
        assertThat(r.shortTermFinancing()).isEqualByComparingTo("2000.00");
        assertThat(r.longTermFinancing()).isEqualByComparingTo("4000.00");
        assertThat(r.treasuryBalance()).isEqualByComparingTo("8000.00");
        assertThat(r.permanentWorkingCapital()).isEqualByComparingTo("9800.00");
        assertThat(r.fleurietType()).isEqualTo(2);
        assertThat(r.unavailableReason()).isNull();

        assertThat(r.dailySales()).isEqualByComparingTo("150.00");
        assertThat(r.dailyPurchases()).isEqualByComparingTo("50.00");
        assertThat(r.receivablesDays()).isEqualByComparingTo("20.00");
        assertThat(r.payablesDays()).isEqualByComparingTo("10.00");
        assertThat(r.inventoryDays()).isEqualTo(20);
        assertThat(r.financialCycleDays()).isEqualByComparingTo("30.00");
        assertThat(r.cycleWorkingCapital()).isEqualByComparingTo("3500.00");
        assertThat(r.salesDays()).isEqualByComparingTo("12.00");
        assertThat(r.annualRevenuePercent()).isEqualByComparingTo("3.3");

        assertThat(r.levers()).extracting(WorkingCapitalNeedCalculator.Lever::days).containsExactly(5, 10, 15);
        assertThat(r.levers().get(0).receivables()).isEqualByComparingTo("750.00");
        assertThat(r.levers().get(0).payables()).isEqualByComparingTo("250.00");
        assertThat(r.levers().get(0).inventory()).isEqualByComparingTo("250.00");
        assertThat(r.levers().get(2).receivables()).isEqualByComparingTo("2250.00");
        assertThat(r.levers().get(2).inventory()).isEqualByComparingTo("750.00");
    }

    @Test
    void debtAgreementsWithoutPaymentStatusMakeTreasuryUnavailableButKeepNcg() {
        var r = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, new BigDecimal("10000.00"), scenario(), 20, null, true);
        assertThat(r.workingCapitalNeed()).isEqualByComparingTo("1800.00");
        assertThat(r.shortTermFinancing()).isEqualByComparingTo("2000.00");
        assertThat(r.treasuryBalance()).isNull();
        assertThat(r.permanentWorkingCapital()).isNull();
        assertThat(r.fleurietType()).isNull();
        assertThat(r.unavailableReason()).isEqualTo("DEBT_AGREEMENTS_WITHOUT_PAYMENT_STATUS");
    }

    @Test
    void informedInventoryWinsAndMissingPmeNeverBecomesAnEstimate() {
        var informed = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, BigDecimal.ZERO, scenario(), 20, new BigDecimal("500.00"), false);
        assertThat(informed.inventory()).isEqualByComparingTo("500.00");
        assertThat(informed.inventorySource()).isEqualTo(InventorySource.INFORMED);
        assertThat(informed.levers().get(0).inventory()).isEqualByComparingTo("125.00");

        var none = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, BigDecimal.ZERO, scenario(), null, null, false);
        assertThat(none.inventory()).isEqualByComparingTo("0.00");
        assertThat(none.inventorySource()).isEqualTo(InventorySource.NONE);
        assertThat(none.inventoryDays()).isNull();
        assertThat(none.financialCycleDays()).isEqualByComparingTo("10.00");
        assertThat(none.levers().get(0).inventory()).isNull();

        var zeroPme = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, BigDecimal.ZERO, scenario(), 0, new BigDecimal("500.00"), false);
        assertThat(zeroPme.levers().get(0).inventory()).isNull();
    }

    @Test
    void zeroDenominatorsAreUnavailableNotZero() {
        var r = WorkingCapitalNeedCalculator.calculate(AS_OF, 3, BigDecimal.ZERO, List.of(), null, null, false);
        assertThat(r.windowFrom()).isEqualTo(AS_OF.minusDays(89));
        assertThat(r.workingCapitalNeed()).isEqualByComparingTo("0.00");
        assertThat(r.dailySales()).isEqualByComparingTo("0.00");
        assertThat(r.receivablesDays()).isNull();
        assertThat(r.payablesDays()).isNull();
        assertThat(r.financialCycleDays()).isNull();
        assertThat(r.cycleWorkingCapital()).isNull();
        assertThat(r.salesDays()).isNull();
        assertThat(r.annualRevenuePercent()).isNull();
        assertThat(r.fleurietType()).isEqualTo(2);
    }

    @Test
    void fleurietTypeFollowsTheReferenceTruthTable() {
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("-1"), new BigDecimal("5"))).isEqualTo(1);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("-1"), new BigDecimal("1"))).isEqualTo(1);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("10"), new BigDecimal("0"))).isEqualTo(2);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("10"), new BigDecimal("-3"))).isEqualTo(3);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("10"), new BigDecimal("-30"))).isEqualTo(4);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("0"), new BigDecimal("-1"))).isEqualTo(4);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("-10"), new BigDecimal("-1"))).isEqualTo(5);
        assertThat(WorkingCapitalNeedCalculator.fleurietType(new BigDecimal("-10"), new BigDecimal("1"))).isEqualTo(6);
    }

    @Test
    void salesFollowTheReferenceEhVendaWhichFiltersOnlyByDreLine() {
        // Referência: ehVenda = l => l.tipo === 'E' && LIN_VENDA.includes(dreDe(l.cat)) — sem filtro de atividade.
        // Uma receita REC de financiamento conta como venda no ciclo, mas não entra em contas a receber.
        var items = new ArrayList<>(scenario());
        items.add(item(INCOME, "300.00", "2026-03-10", "2026-04-09", null, null, FINANCING, REC));
        var r = WorkingCapitalNeedCalculator.calculate(AS_OF, 1, new BigDecimal("10000.00"), items, 20, null, false);
        assertThat(r.dailySales()).isEqualByComparingTo("160.00");
        assertThat(r.receivables()).isEqualByComparingTo("3600.00");
    }

    @Test
    void rejectsUnsupportedBaseWindow() {
        for (int months : new int[] {0, 2, 24}) {
            assertThatThrownBy(() -> WorkingCapitalNeedCalculator.calculate(AS_OF, months, BigDecimal.ZERO, List.of(), null, null, false))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    static List<Item> scenario() {
        var items = new ArrayList<Item>();
        // receitas operacionais
        items.add(item(INCOME, "3000.00", "2026-03-10", "2026-04-09", null, null, OPERATING, REC));
        items.add(item(INCOME, "600.00", "2026-03-01", "2026-03-20", null, null, OPERATING, REC));
        items.add(item(INCOME, "1500.00", "2026-03-05", "2026-03-15", "2026-03-25", "1500.00", OPERATING, REC));
        // receitas fora do ativo operacional
        items.add(item(INCOME, "999.00", "2026-03-10", "2026-04-10", null, null, OPERATING, NAO));
        items.add(item(INCOME, "50.00", "2026-03-10", "2026-04-10", null, null, OPERATING, RFIN));
        items.add(item(INCOME, "700.00", "2026-02-10", "2026-04-10", null, null, FINANCING, REC));
        // compras e despesas operacionais
        items.add(item(EXPENSE, "1200.00", "2026-03-11", "2026-04-10", null, null, OPERATING, CUS));
        items.add(item(EXPENSE, "300.00", "2026-03-04", "2026-03-14", "2026-03-14", "310.00", OPERATING, DADM));
        items.add(item(EXPENSE, "800.00", "2026-03-15", "2026-04-05", null, null, OPERATING, DPES));
        items.add(item(EXPENSE, "250.00", "2026-03-20", "2026-03-25", "2026-04-05", "250.00", OPERATING, DPES));
        items.add(item(EXPENSE, "400.00", "2026-03-15", "2026-04-20", null, null, OPERATING, DTRI));
        items.add(item(EXPENSE, "100.00", "2026-02-01", "2026-04-01", null, null, OPERATING, OUT));
        items.add(item(EXPENSE, "50.00", "2026-03-15", "2026-04-01", null, null, OPERATING, DEP));
        items.add(item(EXPENSE, "5000.00", "2026-03-15", "2026-04-01", null, null, INVESTING, DADM));
        // financiamentos
        items.add(item(EXPENSE, "2000.00", "2026-01-01", "2026-12-31", null, null, FINANCING, DFIN));
        items.add(item(EXPENSE, "4000.00", "2026-01-01", "2027-06-30", null, null, FINANCING, NAO));
        items.add(item(EXPENSE, "900.00", "2026-04-15", "2026-05-15", null, null, FINANCING, DFIN));
        items.add(item(EXPENSE, "800.00", "2026-01-01", "2026-03-01", "2026-03-01", "800.00", FINANCING, DFIN));
        return items;
    }

    static Item item(FinancialDirection direction, String nominal, String document, String due, String paid, String actual,
            CashActivity activity, OperationalDreLine dre) {
        var doc = LocalDate.parse(document);
        return new Item(direction, new BigDecimal(nominal), doc, doc, LocalDate.parse(due),
                paid == null ? null : LocalDate.parse(paid), actual == null ? null : new BigDecimal(actual), activity, dre);
    }
}
