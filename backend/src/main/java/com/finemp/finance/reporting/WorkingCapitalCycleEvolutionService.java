package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evolução mensal do Ciclo financeiro usando exatamente o relatório homologado
 * de cada mês. Cada ponto fecha sua própria posição histórica no fim do mês,
 * sem reaproveitar saldo aberto de hoje.
 */
@Service
public class WorkingCapitalCycleEvolutionService {

    private static final int MAX_MONTHS = 36;

    private final WorkingCapitalCycleService cycle;

    public WorkingCapitalCycleEvolutionService(WorkingCapitalCycleService cycle) {
        this.cycle = cycle;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 10)
    public Report report(
            UUID actor,
            UUID companyId,
            YearMonth fromMonth,
            YearMonth toMonth,
            BigDecimal inventoryDays) {

        if (actor == null
                || companyId == null
                || fromMonth == null
                || toMonth == null
                || fromMonth.isAfter(toMonth)) {
            throw invalid();
        }

        long months = ChronoUnit.MONTHS.between(fromMonth, toMonth) + 1;
        if (months < 1 || months > MAX_MONTHS) {
            throw invalid();
        }

        var points = new ArrayList<Point>((int) months);
        YearMonth current = fromMonth;
        while (!current.isAfter(toMonth)) {
            LocalDate from = current.atDay(1);
            LocalDate asOf = current.atEndOfMonth();

            var monthly = cycle.report(
                    actor,
                    companyId,
                    from,
                    asOf,
                    inventoryDays);

            points.add(new Point(
                    current,
                    asOf,
                    monthly.receivablesDays(),
                    monthly.payablesDays(),
                    monthly.inventoryDays(),
                    monthly.operatingCycleDays(),
                    monthly.financialCycleDays(),
                    monthly.receivablesAnalytics().openAmount(),
                    monthly.receivablesAnalytics().overdueAmount(),
                    monthly.payablesAnalytics().openAmount(),
                    monthly.payablesAnalytics().overdueAmount(),
                    monthly.inventoryDaysSource()));

            current = current.plusMonths(1);
        }

        return new Report(fromMonth, toMonth, List.copyOf(points));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Período da evolução do ciclo financeiro inválido.");
    }

    public record Report(
            YearMonth fromMonth,
            YearMonth toMonth,
            List<Point> points) {
    }

    public record Point(
            YearMonth month,
            LocalDate asOf,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventoryDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal operatingCycleDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal financialCycleDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesOpenAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesOverdueAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesOpenAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesOverdueAmount,
            WorkingCapitalCycleService.InventoryDaysSource inventoryDaysSource) {
    }
}
