package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.finance.reporting.balance.ManagerialBalanceSheetReadService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Indicadores financeiros derivados de fontes oficiais já existentes (#883).
 *
 * Não persiste uma segunda verdade: compõe o Balanço gerencial e a DRE
 * operacional dentro do mesmo snapshot de leitura.
 */
@Service
@ConditionalOnProperty(prefix = "finemp.finance.operational-dre", name = "enabled", havingValue = "true")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 10)
public class FinancialIndicatorsReadService {

    private static final BigDecimal MIN_DENOMINATOR = new BigDecimal("0.004");

    private final ManagerialBalanceSheetReadService balanceSheet;
    private final OperationalDreStatementService dre;

    public FinancialIndicatorsReadService(
            ManagerialBalanceSheetReadService balanceSheet,
            OperationalDreStatementService dre) {
        this.balanceSheet = balanceSheet;
        this.dre = dre;
    }

    public Report report(UUID actor, UUID companyId, int year, int throughMonth) {
        if (year < 1 || year > 9999 || throughMonth < 1 || throughMonth > 12) {
            throw new IllegalArgumentException("Período dos indicadores financeiros inválido.");
        }

        var asOf = YearMonth.of(year, throughMonth).atEndOfMonth();
        var balance = balanceSheet.report(actor, companyId, asOf);
        var dreReport = dre.report(
                actor,
                companyId,
                year,
                1,
                throughMonth,
                OperationalDreStatementService.View.YEAR,
                null);

        BigDecimal netResult = dreReport.subtotals().netResult().total();

        return new Report(
                year,
                throughMonth,
                asOf,
                balance.partial() || dreReport.partial(),
                List.of("MANAGERIAL_BALANCE_SHEET", "OPERATIONAL_DRE"),
                ratio(balance.currentAssets(), balance.currentLiabilities()),
                ratio(balance.cashAndBanks(), balance.currentLiabilities()),
                ratio(balance.totalAssets(), balance.totalLiabilities()),
                ratio(balance.currentAssets().subtract(balance.inventoryValue()), balance.currentLiabilities()),
                percent(balance.totalLiabilities(), balance.totalAssets()),
                percent(balance.nonCurrentLiabilities(), balance.equity()),
                balance.currentAssets().subtract(balance.currentLiabilities()),
                percent(balance.currentLiabilities(), balance.totalLiabilities()),
                percent(balance.nonCurrentAssets(), balance.equity()),
                percent(netResult, balance.totalAssets()),
                percent(netResult, balance.equity()),
                balance.currentAssets(),
                balance.currentLiabilities(),
                balance.cashAndBanks(),
                balance.inventoryValue(),
                balance.nonCurrentAssets(),
                balance.nonCurrentLiabilities(),
                balance.totalLiabilities(),
                netResult,
                balance.totalAssets(),
                balance.equity());
    }

    static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (denominator.abs().compareTo(MIN_DENOMINATOR) <= 0) return null;
        return numerator.divide(denominator, 4, RoundingMode.HALF_UP);
    }

    static BigDecimal percent(BigDecimal numerator, BigDecimal denominator) {
        if (denominator.abs().compareTo(MIN_DENOMINATOR) <= 0) return null;
        return numerator
                .multiply(BigDecimal.valueOf(100))
                .divide(denominator, 1, RoundingMode.HALF_UP);
    }

    public record Report(
            int year,
            int throughMonth,
            java.time.LocalDate asOf,
            boolean partial,
            List<String> coverage,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal currentLiquidity,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal immediateLiquidity,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal generalLiquidity,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal quickLiquidity,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal debtPercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal longTermDebtToEquityPercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal workingCapital,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal debtCompositionPercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal fixedAssetToEquityPercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal roaPercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal roePercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal currentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal currentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cashAndBanks,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventoryValue,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal nonCurrentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal nonCurrentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal netResult,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal equity) {

        public Report {
            coverage = List.copyOf(coverage);
        }
    }
}
