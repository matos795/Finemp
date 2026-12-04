package com.finemp.finance.reporting;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.inventory.InventoryHistoricalPositionReadService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
public class ConsistencyDiagnosticsService {

    private static final int SAMPLE_LIMIT = 50;

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final InventoryHistoricalPositionReadService inventory;
    private final Clock clock;

    public ConsistencyDiagnosticsService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc,
            InventoryHistoricalPositionReadService inventory,
            Clock clock,
            @Value("${finemp.finance.entries.calendar-zone:America/Sao_Paulo}") String calendarZone) {
        this.permissions = permissions;
        this.jdbc = jdbc;
        this.inventory = inventory;
        this.clock = clock.withZone(ZoneId.of(calendarZone));
    }

    public Report report(UUID actor, UUID companyId) {
        boolean contracts = hasAny(
                actor,
                companyId,
                CompanyPermission.CONTRACT_VIEW,
                CompanyPermission.CONTRACT_MANAGE);
        boolean billing = hasAny(
                actor,
                companyId,
                CompanyPermission.BILLING_VIEW,
                CompanyPermission.BILLING_MANAGE);
        boolean debts = hasAny(
                actor,
                companyId,
                CompanyPermission.DEBT_VIEW,
                CompanyPermission.DEBT_MANAGE);
        boolean inventoryAccess = hasAny(
                actor,
                companyId,
                CompanyPermission.INVENTORY_VIEW,
                CompanyPermission.INVENTORY_MANAGE);

        if (!contracts && !billing && !debts && !inventoryAccess) {
            throw new OrganizationAccessDeniedException();
        }

        var checks = new ArrayList<Check>();
        var coverage = new ArrayList<String>();

        if (contracts) {
            checks.add(check(
                    companyId,
                    "CONTRACT_PARTNER_COMPANY",
                    "Contratos com parceiro de outra empresa",
                    """
                    FROM contracts c
                    JOIN business_partners p ON p.id = c.business_partner_id
                    WHERE c.company_id = :company
                      AND p.company_id <> c.company_id
                    """,
                    "c.id"));
            coverage.add("CONTRACTS");
        }

        if (billing) {
            checks.add(check(
                    companyId,
                    "SERVICE_INVOICE_PARTNER_COMPANY",
                    "Notas com parceiro de outra empresa",
                    """
                    FROM service_invoice_drafts n
                    JOIN business_partners p ON p.id = n.business_partner_id
                    WHERE n.company_id = :company
                      AND p.company_id <> n.company_id
                    """,
                    "n.id"));
            coverage.add("SERVICE_INVOICES");
        }

        if (contracts && billing) {
            checks.addAll(List.of(
                    check(
                            companyId,
                            "SERVICE_INVOICE_CONTRACT_COMPANY",
                            "Notas vinculadas a contrato de outra empresa",
                            """
                            FROM service_invoice_drafts n
                            JOIN contracts c ON c.id = n.contract_id
                            WHERE n.company_id = :company
                              AND n.contract_id IS NOT NULL
                              AND c.company_id <> n.company_id
                            """,
                            "n.id"),
                    check(
                            companyId,
                            "SERVICE_INVOICE_CONTRACT_PARTNER",
                            "Notas cujo parceiro difere do contrato vinculado",
                            """
                            FROM service_invoice_drafts n
                            JOIN contracts c ON c.id = n.contract_id
                            WHERE n.company_id = :company
                              AND n.contract_id IS NOT NULL
                              AND n.business_partner_id <> c.business_partner_id
                            """,
                            "n.id")));
            coverage.add("REFERENTIAL_LINKS");
        }

        if (debts) {
            checks.add(check(
                    companyId,
                    "DEBT_INSTALLMENT_LINK_COMPANY",
                    "Vínculos de parcelas cuja dívida pertence a outra empresa",
                    """
                    FROM debt_installment_entry_links link
                    JOIN debt_installments installment
                      ON installment.id = link.debt_installment_id
                    JOIN debt_agreements debt
                      ON debt.id = installment.debt_agreement_id
                    WHERE link.company_id = :company
                      AND debt.company_id <> link.company_id
                    """,
                    "link.id"));
            coverage.add("DEBT_INSTALLMENT_LINKS");
        }

        if (inventoryAccess) {
            var negatives = inventory.negativeProducts(
                    companyId,
                    LocalDate.now(clock),
                    SAMPLE_LIMIT);
            checks.add(new Check(
                    "INVENTORY_NEGATIVE_STOCK",
                    "Produtos com saldo de estoque negativo",
                    negatives.count() > 0 ? "ISSUE" : "OK",
                    negatives.count(),
                    negatives.productIds()));
            coverage.add("INVENTORY_MANUAL_ADJUSTMENTS");
        }

        long issueCount = checks.stream()
                .mapToLong(Check::occurrenceCount)
                .sum();

        return new Report(
                companyId,
                true,
                List.copyOf(coverage),
                issueCount,
                List.copyOf(checks));
    }

    private Check check(
            UUID companyId,
            String code,
            String label,
            String fromWhere,
            String idExpression) {
        var params = new MapSqlParameterSource("company", companyId);

        Long count = jdbc.queryForObject(
                "SELECT count(*) " + fromWhere,
                params,
                Long.class);

        var ids = jdbc.query(
                "SELECT " + idExpression + " AS occurrence_id " + fromWhere
                        + " ORDER BY occurrence_id LIMIT " + SAMPLE_LIMIT,
                params,
                (row, index) -> row.getObject("occurrence_id", UUID.class));

        return new Check(
                code,
                label,
                count != null && count > 0 ? "ISSUE" : "OK",
                count == null ? 0 : count,
                ids);
    }

    private boolean hasAny(
            UUID actor,
            UUID companyId,
            CompanyPermission first,
            CompanyPermission second) {
        return actor != null
                && companyId != null
                && (permissions.hasFreshPermission(actor, companyId, first)
                    || permissions.hasFreshPermission(actor, companyId, second));
    }

    public record Check(
            String code,
            String label,
            String status,
            long occurrenceCount,
            List<UUID> occurrenceIds) {
        public Check {
            occurrenceIds = List.copyOf(occurrenceIds);
        }
    }

    public record Report(
            UUID companyId,
            boolean partial,
            List<String> coverage,
            long issueCount,
            List<Check> checks) {
        public Report {
            coverage = List.copyOf(coverage);
            checks = List.copyOf(checks);
        }
    }
}
