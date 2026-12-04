package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leitura do ciclo financeiro sobre os lançamentos canônicos.
 *
 * <p>O serviço escolhe dados, permissões e PME; as fórmulas de prazo e
 * indicadores ficam em {@link FinancialCycleCalculator}, compartilhadas com a
 * NCG/Fleuriet quando aplicável.
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
public class WorkingCapitalCycleService {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final int DAYS_SCALE = 2;
    private static final int PERCENT_SCALE = 4;
    private static final int PARTNER_LIMIT = 10;

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final WorkingCapitalSettingsService settings;

    public WorkingCapitalCycleService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc,
            WorkingCapitalSettingsService settings) {
        this.permissions = permissions;
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public Report report(
            UUID actor,
            UUID company,
            LocalDate from,
            LocalDate to,
            BigDecimal inventoryDays) {
        requireRead(actor, company);
        validate(from, to, inventoryDays);

        InventoryDaysSource source = InventoryDaysSource.REQUEST;
        if (inventoryDays == null) {
            var configured = settings.configured(company)
                    .map(WorkingCapitalSettings::getInventoryDays)
                    .orElse(null);
            inventoryDays = configured == null ? null : BigDecimal.valueOf(configured);
            source = configured == null ? InventoryDaysSource.NONE : InventoryDaysSource.SETTINGS;
        }

        var params = new MapSqlParameterSource()
                .addValue("company", company)
                .addValue("from", from)
                .addValue("to", to);

        var entries = new ArrayList<FinancialCycleCalculator.Item>();
        RowCallbackHandler collect = rs -> entries.add(
                new FinancialCycleCalculator.Item(
                        FinancialDirection.valueOf(rs.getString("direction")),
                        rs.getBigDecimal("nominal_amount"),
                        rs.getObject("document_date", LocalDate.class),
                        rs.getObject("due_date", LocalDate.class),
                        rs.getObject("payment_date", LocalDate.class),
                        rs.getBigDecimal("actual_paid_amount"),
                        CashActivity.valueOf(rs.getString("activity")),
                        OperationalDreLine.valueOf(rs.getString("dre")),
                        rs.getObject("partner_id", UUID.class),
                        rs.getString("partner_name")));

        /*
         * cicloPeriodo precisa de três populações:
         * - emitidos: document_date na janela;
         * - realizados: payment_date na janela, mesmo se o documento nasceu antes;
         * - abertos na data-base: documento já existente e ainda não quitado em :to.
         */
        jdbc.query("""
                SELECT e.direction,
                       e.nominal_amount,
                       e.document_date,
                       e.due_date,
                       e.payment_date,
                       e.actual_paid_amount,
                       e.partner_id,
                       COALESCE(NULLIF(bp.trade_name,''),bp.name,'') AS partner_name,
                       COALESCE(c.cash_activity,p.cash_activity,'OPERATING') AS activity,
                       COALESCE(c.dre_line,p.dre_line,'NAO') AS dre
                FROM financial_entries e
                JOIN financial_categories c
                  ON c.company_id=e.company_id AND c.id=e.category_id
                LEFT JOIN financial_categories p
                  ON p.company_id=e.company_id AND p.id=c.parent_id
                LEFT JOIN business_partners bp
                  ON bp.company_id=e.company_id AND bp.id=e.partner_id
                WHERE e.company_id=:company
                  AND (e.document_date BETWEEN :from AND :to
                       OR e.payment_date BETWEEN :from AND :to
                       OR (e.document_date<=:to
                           AND (e.payment_date IS NULL OR e.payment_date>:to)))
                ORDER BY e.document_date ASC,e.id ASC
                """,
                params,
                collect);

        var calculated = FinancialCycleCalculator.calculate(from, to, entries);
        var sales = calculated.sales();
        var purchases = calculated.purchases();

        BigDecimal pmr = sales.preferredDays();
        BigDecimal pmp = purchases.preferredDays();
        BigDecimal pme = inventoryDays == null
                ? null
                : inventoryDays.setScale(DAYS_SCALE, RoundingMode.HALF_UP);

        BigDecimal operating = pmr == null || pme == null
                ? null
                : pmr.add(pme, MC);
        BigDecimal financial = operating == null || pmp == null
                ? null
                : operating.subtract(pmp, MC);
        BigDecimal cycleWorkingCapital = financial == null
                ? null
                : sales.daily().multiply(financial, MC);

        return new Report(
                from,
                to,
                calculated.days(),
                sales.emittedTitles(),
                purchases.emittedTitles(),
                sales.settledTitles(),
                purchases.settledTitles(),
                days(sales.grantedDays()),
                days(sales.realDays()),
                days(purchases.grantedDays()),
                days(purchases.realDays()),
                days(pmr),
                days(pmp),
                pme,
                source,
                days(operating),
                days(financial),
                money(sales.daily()),
                money(purchases.daily()),
                cycleWorkingCapital == null ? null : money(cycleWorkingCapital),
                analytics(sales),
                analytics(purchases),
                bands(sales),
                bands(purchases),
                partners(sales),
                partners(purchases));
    }

    private static SideAnalytics analytics(FinancialCycleCalculator.Side side) {
        BigDecimal overduePercent = side.openAmount().signum() > 0
                ? side.overdueAmount().divide(side.openAmount(), MC)
                : null;
        return new SideAnalytics(
                days(side.averageDelayDays()),
                percent(side.onTimePercent()),
                money(side.interestAmount()),
                money(side.discountAmount()),
                money(side.sightAmount()),
                side.anticipated().titles(),
                money(side.anticipated().amount()),
                days(side.anticipated().averageDays()),
                money(side.openAmount()),
                money(side.overdueAmount()),
                percent(overduePercent),
                days(side.openDelayDays()),
                days(side.balanceTermDays()));
    }

    private static List<BandResponse> bands(FinancialCycleCalculator.Side side) {
        return side.bands().stream()
                .map(item -> new BandResponse(
                        item.label(),
                        item.titles(),
                        money(item.amount())))
                .toList();
    }

    private static List<PartnerResponse> partners(FinancialCycleCalculator.Side side) {
        return side.partners().stream()
                .limit(PARTNER_LIMIT)
                .map(item -> new PartnerResponse(
                        item.partnerId(),
                        item.partnerName(),
                        money(item.volume()),
                        days(item.grantedDays()),
                        days(item.realDays()),
                        days(item.averageDelayDays()),
                        money(item.overdueOpen())))
                .toList();
    }

    private void requireRead(UUID actor, UUID company) {
        if (actor == null
                || company == null
                || !permissions.hasFreshPermission(
                        actor,
                        company,
                        CompanyPermission.FINANCIAL_ENTRY_VIEW)
                    && !permissions.hasFreshPermission(
                        actor,
                        company,
                        CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void validate(
            LocalDate from,
            LocalDate to,
            BigDecimal inventoryDays) {
        if (from == null
                || to == null
                || to.isBefore(from)
                || from.getYear() < 1
                || to.getYear() > 9999
                || ChronoUnit.DAYS.between(from, to) > 3660
                || inventoryDays != null
                    && (inventoryDays.signum() < 0
                        || inventoryDays.compareTo(new BigDecimal("3650")) > 0
                        || inventoryDays.stripTrailingZeros().scale() > 2)) {
            throw new IllegalArgumentException("Parâmetros do ciclo financeiro inválidos.");
        }
    }

    private static BigDecimal days(BigDecimal value) {
        return value == null ? null : value.setScale(DAYS_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(BigDecimal value) {
        return value == null
                ? null
                : value.multiply(new BigDecimal("100"), MC)
                        .setScale(PERCENT_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public record Report(
            LocalDate from,
            LocalDate to,
            int periodDays,
            long receivableTitles,
            long payableTitles,
            long receivedTitles,
            long paidTitles,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesGrantedDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesRealDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesGrantedDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesRealDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivablesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payablesDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventoryDays,
            InventoryDaysSource inventoryDaysSource,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal operatingCycleDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal financialCycleDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal dailyRevenue,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal dailyPurchases,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cycleWorkingCapital,
            SideAnalytics receivablesAnalytics,
            SideAnalytics payablesAnalytics,
            List<BandResponse> receivableBands,
            List<BandResponse> payableBands,
            List<PartnerResponse> receivablePartners,
            List<PartnerResponse> payablePartners) {
    }

    public record SideAnalytics(
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal averageDelayDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal onTimePercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal interestAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal discountAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal sightAmount,
            long anticipatedTitles,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal anticipatedAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal anticipatedAverageDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal openAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal overdueAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal overduePercent,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal openDelayDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal balanceTermDays) {
    }

    public record BandResponse(
            String label,
            long titles,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount) {
    }

    public record PartnerResponse(
            UUID partnerId,
            String partnerName,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal volume,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal grantedDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal realDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal averageDelayDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal overdueOpen) {
    }

    /** De onde veio o PME usado no cálculo: requisição, configuração da Company ou nenhum. */
    public enum InventoryDaysSource { REQUEST, SETTINGS, NONE }
}
