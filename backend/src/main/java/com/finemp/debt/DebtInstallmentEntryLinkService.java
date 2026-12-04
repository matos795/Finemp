package com.finemp.debt;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vínculo parcela ↔ lançamento (#772) e leitura da situação derivada. A geração dos
 * lançamentos (incremento B) usará {@link #link}; aqui não se cria lançamento.
 */
@Service
@Transactional(readOnly = true)
public class DebtInstallmentEntryLinkService {

    private final DebtAgreementRepository debts;
    private final DebtInstallmentEntryLinkRepository links;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public DebtInstallmentEntryLinkService(
            DebtAgreementRepository debts,
            DebtInstallmentEntryLinkRepository links,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            JdbcTemplate jdbc,
            Clock clock,
            @Value("${finemp.finance.entries.calendar-zone:America/Sao_Paulo}") String calendarZone) {
        this.debts = debts;
        this.links = links;
        this.companies = companies;
        this.permissions = permissions;
        this.jdbc = jdbc;
        // "Hoje" no mesmo fuso financeiro usado pela leitura de lançamentos, para que a
        // parcela e o lançamento vinculado concordem sobre o que está vencido.
        this.clock = clock.withZone(ZoneId.of(calendarZone));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DebtInstallmentEntryLink link(
            UUID actor,
            UUID companyId,
            UUID debtId,
            int installmentNumber,
            UUID entryId,
            DebtInstallmentComponent component) {

        requireLinkPermissions(actor, companyId);
        Company company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireLinkPermissions(actor, companyId);
        if (entryId == null || component == null) {
            throw new IllegalArgumentException("Vínculo de parcela inválido.");
        }

        DebtAgreement debt = debts.findDetailed(companyId, debtId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Acordo de dívida"));
        DebtInstallment installment = debt.getInstallments().stream()
                .filter(candidate -> candidate.getInstallmentNumber() == installmentNumber)
                .findFirst()
                .orElseThrow(() -> new SaasResourceNotFoundException("Parcela da dívida"));

        // Só lançamento da mesma Company e de saída (pagamento da dívida).
        List<String> direction = jdbc.queryForList(
                "SELECT direction FROM financial_entries WHERE company_id = ? AND id = ?",
                String.class,
                companyId,
                entryId);
        if (direction.isEmpty()) throw new SaasResourceNotFoundException("Lançamento financeiro");
        if (!"EXPENSE".equals(direction.getFirst())) {
            throw new IllegalArgumentException("Parcela de dívida só se vincula a lançamento de saída.");
        }

        try {
            return links.saveAndFlush(new DebtInstallmentEntryLink(
                    company,
                    installment,
                    entryId,
                    component,
                    actor,
                    Instant.now(clock)));
        } catch (DataIntegrityViolationException duplicate) {
            throw new DebtLinkedEntriesConflictException(
                    DebtLinkedEntriesConflictException.Reason.ENTRY_ALREADY_LINKED);
        }
    }

    /** Situação de cada parcela do acordo (chave: id da parcela); sem vínculo = SCHEDULED. */
    Map<UUID, DebtInstallmentSituation> situations(UUID companyId, UUID debtId) {
        Map<UUID, List<DebtInstallmentSituation.EntryFact>> facts = new HashMap<>();
        jdbc.query("""
                SELECT link.debt_installment_id,
                       entry.due_date,
                       entry.payment_date,
                       COALESCE(entry.actual_paid_amount, entry.nominal_amount) AS effective_amount
                  FROM debt_installment_entry_links link
                  JOIN debt_installments installment ON installment.id = link.debt_installment_id
                  JOIN financial_entries entry
                    ON entry.company_id = link.company_id AND entry.id = link.financial_entry_id
                 WHERE link.company_id = ?
                   AND installment.debt_agreement_id = ?
                """,
                row -> {
                    facts.computeIfAbsent(row.getObject(1, UUID.class), ignored -> new ArrayList<>())
                            .add(new DebtInstallmentSituation.EntryFact(
                                    row.getObject(2, LocalDate.class),
                                    row.getObject(3, LocalDate.class),
                                    row.getBigDecimal(4)));
                },
                companyId,
                debtId);

        return derive(facts);
    }

    /**
     * Situação derivada em lote para uma página de parcelas.
     *
     * <p>Ausência no mapa significa SCHEDULED, exatamente como em {@link #situations}.
     * A consulta única evita N+1 no cronograma global.
     */
    Map<UUID, DebtInstallmentSituation> situationsForInstallments(
            UUID companyId,
            Collection<UUID> installmentIds) {

        if (companyId == null || installmentIds == null || installmentIds.isEmpty()) {
            return Map.of();
        }

        List<UUID> ids = installmentIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) return Map.of();

        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        Object[] args = new Object[ids.size() + 1];
        args[0] = companyId;
        for (int index = 0; index < ids.size(); index++) {
            args[index + 1] = ids.get(index);
        }

        Map<UUID, List<DebtInstallmentSituation.EntryFact>> facts = new HashMap<>();
        jdbc.query("""
                SELECT link.debt_installment_id,
                       entry.due_date,
                       entry.payment_date,
                       COALESCE(entry.actual_paid_amount, entry.nominal_amount) AS effective_amount
                  FROM debt_installment_entry_links link
                  JOIN financial_entries entry
                    ON entry.company_id = link.company_id AND entry.id = link.financial_entry_id
                 WHERE link.company_id = ?
                   AND link.debt_installment_id IN (%s)
                """.formatted(placeholders),
                row -> {
                    facts.computeIfAbsent(row.getObject(1, UUID.class), ignored -> new ArrayList<>())
                            .add(new DebtInstallmentSituation.EntryFact(
                                    row.getObject(2, LocalDate.class),
                                    row.getObject(3, LocalDate.class),
                                    row.getBigDecimal(4)));
                },
                args);

        return derive(facts);
    }

    private Map<UUID, DebtInstallmentSituation> derive(
            Map<UUID, List<DebtInstallmentSituation.EntryFact>> facts) {
        LocalDate today = LocalDate.now(clock);
        Map<UUID, DebtInstallmentSituation> result = new HashMap<>();
        facts.forEach((installmentId, entries) ->
                result.put(installmentId, DebtInstallmentSituation.derive(entries, today)));
        return result;
    }

    boolean hasLinks(UUID companyId, UUID debtId) {
        return links.existsForAgreement(companyId, debtId);
    }

    private void requireLinkPermissions(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.DEBT_MANAGE)
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }
}
