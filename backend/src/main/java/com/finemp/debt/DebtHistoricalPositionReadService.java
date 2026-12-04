package com.finemp.debt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posição histórica do principal das dívidas para relatórios patrimoniais.
 *
 * <p>Não autoriza usuário nem expõe HTTP. O chamador autoriza sua capability.
 * O principal de uma parcela deixa de compor a posição apenas quando existe
 * vínculo PRINCIPAL com FinancialEntry ainda baixado e payment_date <= asOf.
 */
@Service
@Transactional(readOnly = true)
public class DebtHistoricalPositionReadService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final NamedParameterJdbcTemplate jdbc;

    public DebtHistoricalPositionReadService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Position read(UUID companyId, LocalDate asOf) {
        if (companyId == null || asOf == null) {
            throw new IllegalArgumentException("Posição histórica de dívidas inválida.");
        }

        var params = new MapSqlParameterSource()
                .addValue("company", companyId)
                .addValue("asOf", asOf)
                .addValue("cutoff", asOf.plusDays(365));

        Position position = jdbc.queryForObject(
                """
                SELECT
                    COALESCE(SUM(CASE
                        WHEN i.due_date <= :cutoff
                         AND NOT EXISTS (
                            SELECT 1
                              FROM debt_installment_entry_links link
                              JOIN financial_entries entry
                                ON entry.id = link.financial_entry_id
                               AND entry.company_id = link.company_id
                             WHERE link.company_id = :company
                               AND link.debt_installment_id = i.id
                               AND link.component = 'PRINCIPAL'
                               AND entry.payment_date IS NOT NULL
                               AND entry.payment_date <= :asOf
                         )
                        THEN i.amortization_amount
                        ELSE 0
                    END), 0) AS current_principal,
                    COALESCE(SUM(CASE
                        WHEN i.due_date > :cutoff
                         AND NOT EXISTS (
                            SELECT 1
                              FROM debt_installment_entry_links link
                              JOIN financial_entries entry
                                ON entry.id = link.financial_entry_id
                               AND entry.company_id = link.company_id
                             WHERE link.company_id = :company
                               AND link.debt_installment_id = i.id
                               AND link.component = 'PRINCIPAL'
                               AND entry.payment_date IS NOT NULL
                               AND entry.payment_date <= :asOf
                         )
                        THEN i.amortization_amount
                        ELSE 0
                    END), 0) AS non_current_principal,
                    COUNT(*) FILTER (
                        WHERE i.due_date <= :cutoff
                          AND NOT EXISTS (
                            SELECT 1
                              FROM debt_installment_entry_links link
                              JOIN financial_entries entry
                                ON entry.id = link.financial_entry_id
                               AND entry.company_id = link.company_id
                             WHERE link.company_id = :company
                               AND link.debt_installment_id = i.id
                               AND link.component = 'PRINCIPAL'
                               AND entry.payment_date IS NOT NULL
                               AND entry.payment_date <= :asOf
                          )
                    ) AS current_installments,
                    COUNT(*) FILTER (
                        WHERE i.due_date > :cutoff
                          AND NOT EXISTS (
                            SELECT 1
                              FROM debt_installment_entry_links link
                              JOIN financial_entries entry
                                ON entry.id = link.financial_entry_id
                               AND entry.company_id = link.company_id
                             WHERE link.company_id = :company
                               AND link.debt_installment_id = i.id
                               AND link.component = 'PRINCIPAL'
                               AND entry.payment_date IS NOT NULL
                               AND entry.payment_date <= :asOf
                          )
                    ) AS non_current_installments
                  FROM debt_installments i
                  JOIN debt_agreements a ON a.id = i.debt_agreement_id
                 WHERE a.company_id = :company
                   AND COALESCE(a.reference_date, a.first_due_date) <= :asOf
                """,
                params,
                (rs, row) -> new Position(
                        money(rs.getBigDecimal("current_principal")),
                        money(rs.getBigDecimal("non_current_principal")),
                        rs.getLong("current_installments"),
                        rs.getLong("non_current_installments")));

        return position == null ? Position.zero() : position;
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? ZERO : value).setScale(2, RoundingMode.UNNECESSARY);
    }

    public record Position(
            BigDecimal currentPrincipal,
            BigDecimal nonCurrentPrincipal,
            long currentInstallments,
            long nonCurrentInstallments) {

        static Position zero() {
            return new Position(ZERO, ZERO, 0, 0);
        }
    }
}
