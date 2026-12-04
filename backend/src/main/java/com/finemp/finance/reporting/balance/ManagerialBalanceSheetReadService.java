package com.finemp.finance.reporting.balance;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.assets.AssetHistoricalPositionReadService;
import com.finemp.debt.DebtHistoricalPositionReadService;
import com.finemp.inventory.InventoryHistoricalPositionReadService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
public class ManagerialBalanceSheetReadService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final AssetHistoricalPositionReadService assetPosition;
    private final DebtHistoricalPositionReadService debtPosition;
    private final InventoryHistoricalPositionReadService inventoryPosition;

    public ManagerialBalanceSheetReadService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc,
            AssetHistoricalPositionReadService assetPosition,
            DebtHistoricalPositionReadService debtPosition,
            InventoryHistoricalPositionReadService inventoryPosition) {
        this.permissions = permissions;
        this.jdbc = jdbc;
        this.assetPosition = assetPosition;
        this.debtPosition = debtPosition;
        this.inventoryPosition = inventoryPosition;
    }

    public Report report(UUID actor, UUID companyId, LocalDate asOf) {
        requireRead(actor, companyId);
        validate(asOf);

        var params = new MapSqlParameterSource()
                .addValue("company", companyId)
                .addValue("asOf", asOf);

        Position position = jdbc.queryForObject(
                """
                WITH account_deltas AS (
                    SELECT bank_account_id,
                           SUM(CASE
                               WHEN direction='INCOME' THEN COALESCE(actual_paid_amount, nominal_amount)
                               WHEN direction='EXPENSE' THEN -COALESCE(actual_paid_amount, nominal_amount)
                               ELSE 0
                           END) AS delta
                      FROM financial_entries
                     WHERE company_id=:company
                       AND payment_date IS NOT NULL
                       AND payment_date<=:asOf
                     GROUP BY bank_account_id

                    UNION ALL

                    SELECT destination_bank_account_id, SUM(amount)
                      FROM financial_bank_transfers
                     WHERE company_id=:company
                       AND transfer_date<=:asOf
                     GROUP BY destination_bank_account_id

                    UNION ALL

                    SELECT origin_bank_account_id, -SUM(amount)
                      FROM financial_bank_transfers
                     WHERE company_id=:company
                       AND transfer_date<=:asOf
                     GROUP BY origin_bank_account_id
                ),
                balance_deltas AS (
                    SELECT bank_account_id, SUM(delta) AS delta
                      FROM account_deltas
                     GROUP BY bank_account_id
                ),
                bank_position AS (
                    SELECT COALESCE(SUM(
                               b.opening_balance + COALESCE(d.delta, 0)
                           ), 0) AS amount
                      FROM financial_bank_accounts b
                      LEFT JOIN balance_deltas d ON d.bank_account_id=b.id
                     WHERE b.company_id=:company
                       AND b.opening_date<=:asOf
                ),
                open_entries AS (
                    SELECT direction,
                           COUNT(*) AS title_count,
                           COALESCE(SUM(nominal_amount), 0) AS amount
                      FROM financial_entries
                     WHERE company_id=:company
                       AND document_date<=:asOf
                       AND (payment_date IS NULL OR payment_date>:asOf)
                       AND NOT (
                           direction='EXPENSE'
                           AND EXISTS (
                               SELECT 1
                                 FROM debt_installment_entry_links debt_link
                                WHERE debt_link.company_id=:company
                                  AND debt_link.financial_entry_id=financial_entries.id
                                  AND debt_link.component='PRINCIPAL'
                           )
                       )
                     GROUP BY direction
                ),
                manual AS (
                    SELECT adjustment_group,
                           COALESCE(SUM(amount), 0) AS amount
                      FROM managerial_balance_adjustments
                     WHERE company_id=:company
                       AND active=TRUE
                       AND valid_from<=:asOf
                       AND (valid_until IS NULL OR valid_until>=:asOf)
                     GROUP BY adjustment_group
                )
                SELECT
                    (SELECT amount FROM bank_position) AS cash_and_banks,
                    COALESCE((SELECT amount FROM open_entries WHERE direction='INCOME'), 0) AS receivables,
                    COALESCE((SELECT title_count FROM open_entries WHERE direction='INCOME'), 0) AS receivable_count,
                    COALESCE((SELECT amount FROM open_entries WHERE direction='EXPENSE'), 0) AS payables,
                    COALESCE((SELECT title_count FROM open_entries WHERE direction='EXPENSE'), 0) AS payable_count,
                    COALESCE((SELECT amount FROM manual WHERE adjustment_group='OUTROS_CREDITOS'), 0) AS other_credits,
                    COALESCE((SELECT amount FROM manual WHERE adjustment_group='BENS_DIREITOS'), 0) AS manual_non_current_assets,
                    COALESCE((SELECT amount FROM manual WHERE adjustment_group='OUTRAS_OBRIGACOES_CP'), 0) AS other_current_liabilities,
                    COALESCE((SELECT amount FROM manual WHERE adjustment_group='OUTRAS_OBRIGACOES_LP'), 0) AS other_non_current_liabilities
                """,
                params,
                (rs, row) -> new Position(
                        money(rs.getBigDecimal("cash_and_banks")),
                        money(rs.getBigDecimal("receivables")),
                        rs.getLong("receivable_count"),
                        money(rs.getBigDecimal("payables")),
                        rs.getLong("payable_count"),
                        money(rs.getBigDecimal("other_credits")),
                        money(rs.getBigDecimal("manual_non_current_assets")),
                        money(rs.getBigDecimal("other_current_liabilities")),
                        money(rs.getBigDecimal("other_non_current_liabilities"))));

        if (position == null) {
            position = Position.zero();
        }

        var assetPositionAtDate = assetPosition.read(companyId, asOf);
        var debtPositionAtDate = debtPosition.read(companyId, asOf);
        var inventoryPositionAtDate = inventoryPosition.read(companyId, asOf);

        var manualItems = jdbc.query(
                """
                SELECT id, description, adjustment_group, amount, valid_from, valid_until
                  FROM managerial_balance_adjustments
                 WHERE company_id=:company
                   AND active=TRUE
                   AND valid_from<=:asOf
                   AND (valid_until IS NULL OR valid_until>=:asOf)
                 ORDER BY adjustment_group, lower(description), id
                """,
                params,
                (rs, row) -> new ManualAdjustmentItem(
                        rs.getObject("id", UUID.class),
                        rs.getString("description"),
                        ManagerialBalanceAdjustmentGroup.valueOf(
                                rs.getString("adjustment_group")),
                        money(rs.getBigDecimal("amount")),
                        rs.getObject("valid_from", LocalDate.class),
                        rs.getObject("valid_until", LocalDate.class)));

        BigDecimal currentAssets = position.cashAndBanks()
                .add(position.receivables())
                .add(inventoryPositionAtDate.knownValue())
                .add(position.otherCredits());
        BigDecimal nonCurrentAssets = assetPositionAtDate.bookValue()
                .add(position.manualNonCurrentAssets());
        BigDecimal totalAssets = currentAssets.add(nonCurrentAssets);

        BigDecimal currentLiabilities = position.payables()
                .add(debtPositionAtDate.currentPrincipal())
                .add(position.otherCurrentLiabilities());
        BigDecimal nonCurrentLiabilities = debtPositionAtDate.nonCurrentPrincipal()
                .add(position.otherNonCurrentLiabilities());
        BigDecimal totalLiabilities = currentLiabilities.add(nonCurrentLiabilities);
        BigDecimal equity = totalAssets.subtract(totalLiabilities);

        return new Report(
                asOf,
                true,
                List.of(
                        Source.BANK_ACCOUNTS,
                        Source.RECEIVABLES,
                        Source.PAYABLES,
                        Source.MANUAL_ADJUSTMENTS,
                        Source.ASSETS,
                        Source.DEBTS),
                List.of(
                        new PartialSource(
                                Source.INVENTORY,
                                inventoryPositionAtDate.coverage(),
                                "Estoque inclui somente ajustes manuais; itens de lançamentos e NF-e ainda não fazem parte do Kardex.",
                                inventoryPositionAtDate.unvaluedProducts())),
                List.of(),
                money(position.cashAndBanks()),
                money(position.receivables()),
                position.receivableCount(),
                money(inventoryPositionAtDate.knownValue()),
                inventoryPositionAtDate.valuedProducts(),
                inventoryPositionAtDate.unvaluedProducts(),
                money(position.otherCredits()),
                money(currentAssets),
                money(assetPositionAtDate.bookValue()),
                assetPositionAtDate.activeCount(),
                money(position.manualNonCurrentAssets()),
                money(nonCurrentAssets),
                money(totalAssets),
                money(position.payables()),
                position.payableCount(),
                money(debtPositionAtDate.currentPrincipal()),
                debtPositionAtDate.currentInstallments(),
                money(position.otherCurrentLiabilities()),
                money(currentLiabilities),
                money(debtPositionAtDate.nonCurrentPrincipal()),
                debtPositionAtDate.nonCurrentInstallments(),
                money(position.otherNonCurrentLiabilities()),
                money(nonCurrentLiabilities),
                money(totalLiabilities),
                money(equity),
                List.copyOf(manualItems));
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(
                        actor,
                        companyId,
                        CompanyPermission.BALANCE_SHEET_VIEW)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void validate(LocalDate asOf) {
        if (asOf == null || asOf.getYear() < 1 || asOf.getYear() > 9999) {
            throw new IllegalArgumentException("Data-base do Balanço inválida.");
        }
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? ZERO : value).setScale(2, RoundingMode.UNNECESSARY);
    }

    private record Position(
            BigDecimal cashAndBanks,
            BigDecimal receivables,
            long receivableCount,
            BigDecimal payables,
            long payableCount,
            BigDecimal otherCredits,
            BigDecimal manualNonCurrentAssets,
            BigDecimal otherCurrentLiabilities,
            BigDecimal otherNonCurrentLiabilities) {

        static Position zero() {
            return new Position(ZERO, ZERO, 0, ZERO, 0, ZERO, ZERO, ZERO, ZERO);
        }
    }

    public enum Source {
        BANK_ACCOUNTS,
        RECEIVABLES,
        PAYABLES,
        MANUAL_ADJUSTMENTS,
        ASSETS,
        DEBTS,
        INVENTORY
    }

    public record PartialSource(
            Source source,
            List<String> coverage,
            String reason,
            long unresolvedItems) {
        public PartialSource {
            coverage = List.copyOf(coverage);
        }
    }

    public record MissingSource(Source source, String reason) {
    }

    public record ManualAdjustmentItem(
            UUID id,
            String description,
            ManagerialBalanceAdjustmentGroup group,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount,
            LocalDate validFrom,
            LocalDate validUntil) {
    }

    public record Report(
            LocalDate asOf,
            boolean partial,
            List<Source> coveredSources,
            List<PartialSource> partialSources,
            List<MissingSource> unavailableSources,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal cashAndBanks,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal receivables,
            long receivableCount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal inventoryValue,
            long inventoryValuedProducts,
            long inventoryUnvaluedProducts,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal otherCurrentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal currentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal assetBookValue,
            long assetCount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal otherNonCurrentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal nonCurrentAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalAssets,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal payables,
            long payableCount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal debtCurrentLiabilities,
            long debtCurrentInstallments,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal otherCurrentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal currentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal debtNonCurrentLiabilities,
            long debtNonCurrentInstallments,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal otherNonCurrentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal nonCurrentLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalLiabilities,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal equity,
            List<ManualAdjustmentItem> manualAdjustments) {

        public Report {
            coveredSources = List.copyOf(coveredSources);
            partialSources = List.copyOf(partialSources);
            unavailableSources = List.copyOf(unavailableSources);
            manualAdjustments = List.copyOf(manualAdjustments);
        }
    }
}
