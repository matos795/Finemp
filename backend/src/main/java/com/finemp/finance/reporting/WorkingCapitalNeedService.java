package com.finemp.finance.reporting;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** #732 — leitura do Capital de giro (NCG/Fleuriet). Todos os cálculos ficam em {@link WorkingCapitalNeedCalculator}. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
public class WorkingCapitalNeedService {

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final WorkingCapitalSettingsService settings;

    public WorkingCapitalNeedService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc,
            WorkingCapitalSettingsService settings) {
        this.permissions = permissions;
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public WorkingCapitalNeedCalculator.Result report(UUID actor, UUID company, LocalDate asOf, int baseMonths) {
        requireRead(actor, company);
        if (asOf == null
                || asOf.getYear() < 2
                || asOf.getYear() > 9998
                || !WorkingCapitalNeedCalculator.BASE_MONTHS.contains(baseMonths)) {
            throw new IllegalArgumentException("Parâmetros do capital de giro inválidos.");
        }
        LocalDate from = asOf.minusDays(baseMonths * 30L - 1);
        var params = new MapSqlParameterSource()
                .addValue("company", company)
                .addValue("asOf", asOf)
                .addValue("from", from);

        BigDecimal cash = jdbc.queryForObject("""
                SELECT COALESCE((SELECT SUM(opening_balance) FROM financial_bank_accounts WHERE company_id=:company),0)
                     + COALESCE((SELECT SUM(CASE WHEN direction='INCOME' THEN COALESCE(actual_paid_amount,nominal_amount)
                                                 ELSE -COALESCE(actual_paid_amount,nominal_amount) END)
                                 FROM financial_entries
                                 WHERE company_id=:company AND payment_date IS NOT NULL AND payment_date<=:asOf),0)
                """, params, BigDecimal.class);

        var items = jdbc.query("""
                SELECT e.direction,e.nominal_amount,e.document_date,e.entry_date,e.due_date,e.payment_date,e.actual_paid_amount,
                       COALESCE(c.cash_activity,p.cash_activity,'OPERATING') AS activity,
                       COALESCE(c.dre_line,p.dre_line,'NAO') AS dre
                FROM financial_entries e
                JOIN financial_categories c ON c.company_id=e.company_id AND c.id=e.category_id
                LEFT JOIN financial_categories p ON p.company_id=e.company_id AND p.id=c.parent_id
                WHERE e.company_id=:company
                  AND (e.payment_date IS NULL OR e.payment_date>=:from OR e.document_date>=:from)
                ORDER BY e.document_date,e.id
                """, params, (rs, row) -> new WorkingCapitalNeedCalculator.Item(
                        FinancialDirection.valueOf(rs.getString("direction")),
                        rs.getBigDecimal("nominal_amount"),
                        rs.getObject("document_date", LocalDate.class),
                        rs.getObject("entry_date", LocalDate.class),
                        rs.getObject("due_date", LocalDate.class),
                        rs.getObject("payment_date", LocalDate.class),
                        rs.getBigDecimal("actual_paid_amount"),
                        CashActivity.valueOf(rs.getString("activity")),
                        OperationalDreLine.valueOf(rs.getString("dre"))));

        Boolean debts = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM debt_agreements WHERE company_id=:company)", params, Boolean.class);
        var configured = settings.configured(company);

        return WorkingCapitalNeedCalculator.calculate(
                asOf,
                baseMonths,
                cash,
                items,
                configured.map(WorkingCapitalSettings::getInventoryDays).orElse(null),
                configured.map(WorkingCapitalSettings::getInformedInventoryAmount).orElse(null),
                Boolean.TRUE.equals(debts));
    }

    private void requireRead(UUID actor, UUID company) {
        if (actor == null || company == null) throw new OrganizationAccessDeniedException();
        boolean entries = permissions.hasFreshPermission(actor, company, CompanyPermission.FINANCIAL_ENTRY_VIEW)
                || permissions.hasFreshPermission(actor, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE);
        boolean banks = permissions.hasFreshPermission(actor, company, CompanyPermission.BANK_ACCOUNT_VIEW)
                || permissions.hasFreshPermission(actor, company, CompanyPermission.BANK_ACCOUNT_MANAGE);
        if (!entries || !banks) throw new OrganizationAccessDeniedException();
    }
}
