package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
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
 * Recebimentos por forma (#717, decisão B da #714).
 *
 * <ul>
 *   <li>RECEIVED: receitas baixadas no período (data de pagamento), pelo valor efetivo e pela
 *   <b>forma efetiva da baixa</b> ({@code settlement_payment_method}). Baixas sem forma efetiva
 *   (históricas ou não informadas) vêm com forma {@code null}: nunca herdam a forma planejada.</li>
 *   <li>OPEN: receitas em aberto que vencem no período, pelo valor nominal e pela
 *   <b>forma planejada</b> do lançamento.</li>
 * </ul>
 * É realização de caixa, não faturamento nem catálogo de formas.
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
public class ReceivedPaymentsByMethodService {

    public enum Basis { RECEIVED, OPEN }

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;

    public ReceivedPaymentsByMethodService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc) {
        this.permissions = permissions;
        this.jdbc = jdbc;
    }

    public Report report(UUID actor, UUID company, LocalDate from, LocalDate to) {
        return report(actor, company, from, to, Basis.RECEIVED);
    }

    public Report report(UUID actor, UUID company, LocalDate from, LocalDate to, Basis basis) {
        requireRead(actor, company);
        if (basis == null) {
            throw new IllegalArgumentException("Base de recebimentos inválida.");
        }
        if (from == null || to == null || to.isBefore(from)) {
            throw new IllegalArgumentException("Período de recebimentos inválido.");
        }

        var params = new MapSqlParameterSource()
                .addValue("company", company)
                .addValue("from", from)
                .addValue("to", to);

        // Forma vazia/ausente sai como NULL (desconhecida); a apresentação decide o rótulo.
        String sql = basis == Basis.RECEIVED
                ? """
                SELECT
                    NULLIF(btrim(settlement_payment_method), '') AS payment_method,
                    count(*) AS payment_count,
                    sum(COALESCE(actual_paid_amount, nominal_amount)) AS total_amount
                FROM financial_entries
                WHERE company_id=:company
                  AND direction='INCOME'
                  AND payment_date IS NOT NULL
                  AND payment_date BETWEEN :from AND :to
                GROUP BY 1
                ORDER BY total_amount DESC, payment_method ASC NULLS LAST
                """
                : """
                SELECT
                    NULLIF(btrim(payment_method), '') AS payment_method,
                    count(*) AS payment_count,
                    sum(nominal_amount) AS total_amount
                FROM financial_entries
                WHERE company_id=:company
                  AND direction='INCOME'
                  AND payment_date IS NULL
                  AND due_date BETWEEN :from AND :to
                GROUP BY 1
                ORDER BY total_amount DESC, payment_method ASC NULLS LAST
                """;

        var methods = new ArrayList<MethodTotal>();
        RowCallbackHandler collect = rs -> methods.add(new MethodTotal(
                rs.getString("payment_method"),
                rs.getLong("payment_count"),
                money(rs.getBigDecimal("total_amount"))));
        jdbc.query(sql, params, collect);

        BigDecimal totalAmount = methods.stream()
                .map(MethodTotal::totalAmount)
                .reduce(zero(), BigDecimal::add);
        long totalCount = methods.stream()
                .mapToLong(MethodTotal::paymentCount)
                .sum();

        return new Report(
                basis,
                from,
                to,
                totalCount,
                totalAmount,
                methods);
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

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    private static BigDecimal money(BigDecimal value) {
        if (value == null) {
            return zero();
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** {@code paymentMethod} null = forma desconhecida/não informada (não é uma forma). */
    public record MethodTotal(
            String paymentMethod,
            long paymentCount,
            @JsonFormat(shape = JsonFormat.Shape.STRING)
            BigDecimal totalAmount) {
    }

    public record Report(
            Basis basis,
            LocalDate from,
            LocalDate to,
            long totalCount,
            @JsonFormat(shape = JsonFormat.Shape.STRING)
            BigDecimal totalAmount,
            List<MethodTotal> methods) {

        public Report {
            methods = List.copyOf(methods);
        }
    }
}
