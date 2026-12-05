package com.finemp.contracts;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Faturamento do mês (#383): ocorrências de cobrança geradas a partir dos contratos.
 *
 * <p>A geração até uma competência alvo cria, uma única vez por contrato + competência, todas as
 * competências do ciclo ainda não geradas (inclusive anteriores). Contratos inativos não geram.
 * Gerações concorrentes da mesma empresa são serializadas pelo bloqueio da empresa — o mesmo usado
 * pela edição de contratos — e a restrição única garante que nada se duplica.
 */
@Service
@Transactional(readOnly = true)
public class BillingOccurrenceService {

    private final ContractRepository contracts;
    private final BillingOccurrenceRepository occurrences;
    private final BillingOccurrenceEntryLinkRepository entryLinks;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final ContractAdjustmentRepository adjustments;

    public BillingOccurrenceService(
            ContractRepository contracts,
            BillingOccurrenceRepository occurrences,
            BillingOccurrenceEntryLinkRepository entryLinks,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            ContractAdjustmentRepository adjustments) {
        this.contracts = contracts;
        this.occurrences = occurrences;
        this.entryLinks = entryLinks;
        this.companies = companies;
        this.permissions = permissions;
        this.adjustments = adjustments;
    }

    /** Geradas e pendentes vêm do mesmo snapshot: uma geração concorrente não some do relatório. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report report(UUID actor, UUID companyId, YearMonth competence, int page, int size) {
        requireRead(actor, companyId);
        if (competence == null || page < 0 || size < 1 || size > 100) throw invalid();

        LocalDate day = competence.atDay(1);
        var generated = occurrences.findByCompanyIdAndCompetence(companyId, day);
        var linkedOccurrences = new HashSet<UUID>();
        if (!generated.isEmpty()) {
            for (var link : entryLinks.findByOccurrences(
                    companyId,
                    generated.stream().map(BillingOccurrence::getId).toList())) {
                linkedOccurrences.add(link.getOccurrence().getId());
            }
        }

        var lines = new ArrayList<Line>();
        for (var occurrence : generated) {
            lines.add(generatedLine(
                    occurrence,
                    linkedOccurrences.contains(occurrence.getId())));
        }

        var plan = pending(companyId, competence);
        lines.addAll(plan.targetLines());
        lines.sort(Comparator.comparing(Line::dueDate)
                .thenComparing(Line::description)
                .thenComparing(line -> line.contractId().toString()));

        BigDecimal generatedIncome = sum(lines, LineStatus.GENERATED, ContractDirection.INCOME);
        BigDecimal generatedExpense = sum(lines, LineStatus.GENERATED, ContractDirection.EXPENSE);
        BigDecimal pendingIncome = sum(lines, LineStatus.PENDING, ContractDirection.INCOME);
        BigDecimal pendingExpense = sum(lines, LineStatus.PENDING, ContractDirection.EXPENSE);

        int from = (int) Math.min((long) page * size, lines.size());
        int to = Math.min(from + size, lines.size());
        int totalPages = (lines.size() + size - 1) / size;

        return new Report(
                competence.toString(),
                generatedIncome,
                generatedExpense,
                pendingIncome,
                pendingExpense,
                plan.total(),
                plan.beforeTarget(),
                new PagedResponse<>(lines.subList(from, to), page, size, lines.size(), totalPages));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Generation generate(UUID actor, UUID companyId, YearMonth target) {
        requireManage(actor, companyId);
        if (target == null) throw invalid();
        companies.findLockedById(companyId).orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);

        var generated = generatedKeys(companyId, target);
        Instant now = Instant.now();
        int created = 0;
        int createdBefore = 0;
        var active = contracts.activeStartedBy(companyId, target.atEndOfMonth());
        var histories = histories(companyId, active);
        for (var contract : active) {
            var values = contract.getValues();
            var schedule = values.schedule();
            var history = histories.getOrDefault(contract.getId(), List.of());
            for (YearMonth competence : schedule.competencesThrough(target)) {
                if (generated.contains(key(contract.getId(), competence))) continue;
                int inserted = occurrences.insertIfAbsent(
                        UUID.randomUUID(),
                        companyId,
                        contract.getId(),
                        competence.atDay(1),
                        schedule.dueDate(competence),
                        ContractEffectiveAmountResolver.amountFor(
                                values.monthlyAmount(), history, competence),
                        values.direction().name(),
                        values.description(),
                        values.billingPeriodMonths(),
                        contract.getVersion(),
                        actor,
                        now);
                created += inserted;
                if (inserted > 0 && competence.isBefore(target)) createdBefore++;
            }
        }
        return new Generation(target.toString(), created, createdBefore);
    }

    private Plan pending(UUID companyId, YearMonth target) {
        var generated = generatedKeys(companyId, target);
        var targetLines = new ArrayList<Line>();
        int total = 0;
        int before = 0;
        var active = contracts.activeStartedBy(companyId, target.atEndOfMonth());
        var histories = histories(companyId, active);
        for (var contract : active) {
            var schedule = contract.getValues().schedule();
            var history = histories.getOrDefault(contract.getId(), List.of());
            for (YearMonth competence : schedule.competencesThrough(target)) {
                if (generated.contains(key(contract.getId(), competence))) continue;
                total++;
                if (competence.isBefore(target)) {
                    before++;
                } else {
                    targetLines.add(pendingLine(
                            contract,
                            schedule.dueDate(competence),
                            ContractEffectiveAmountResolver.amountFor(
                                    contract.getValues().monthlyAmount(), history, competence)));
                }
            }
        }
        return new Plan(targetLines, total, before);
    }

    private Set<String> generatedKeys(UUID companyId, YearMonth through) {
        var keys = new HashSet<String>();
        for (var row : occurrences.generatedThrough(companyId, through.atDay(1))) {
            keys.add(key(row.getContractId(), YearMonth.from(row.getCompetence())));
        }
        return keys;
    }

    private static String key(UUID contractId, YearMonth competence) {
        return contractId + "|" + competence;
    }

    private static Line generatedLine(BillingOccurrence occurrence, boolean financialEntryLinked) {
        var contract = occurrence.getContract();
        return new Line(
                contract.getId(),
                occurrence.getId(),
                financialEntryLinked,
                contract.getBusinessPartner().getId(),
                partnerName(contract),
                occurrence.getDirection(),
                occurrence.getDescription(),
                occurrence.getBillingPeriodMonths(),
                occurrence.getDueDate(),
                occurrence.getAmount(),
                LineStatus.GENERATED);
    }

    /** Histórico de reajustes por contrato (#810), numa única consulta. */
    private java.util.Map<UUID, List<ContractEffectiveAmountResolver.AppliedAdjustment>> histories(
            UUID companyId, List<Contract> active) {
        if (active.isEmpty()) return java.util.Map.of();
        var result = new java.util.HashMap<UUID, List<ContractEffectiveAmountResolver.AppliedAdjustment>>();
        for (var adjustment : adjustments.histories(
                companyId, active.stream().map(Contract::getId).toList())) {
            result.computeIfAbsent(adjustment.getContractId(), id -> new ArrayList<>())
                    .add(adjustment.applied());
        }
        return result;
    }

    private static Line pendingLine(Contract contract, LocalDate dueDate, BigDecimal amount) {
        var values = contract.getValues();
        return new Line(
                contract.getId(),
                null,
                false,
                contract.getBusinessPartner().getId(),
                partnerName(contract),
                values.direction(),
                values.description(),
                values.billingPeriodMonths(),
                dueDate,
                amount,
                LineStatus.PENDING);
    }

    private static String partnerName(Contract contract) {
        var profile = contract.getBusinessPartner().getProfile();
        return profile.tradeName().isBlank() ? profile.name() : profile.tradeName();
    }

    private static BigDecimal sum(List<Line> lines, LineStatus status, ContractDirection direction) {
        return lines.stream()
                .filter(line -> line.status() == status && line.direction() == direction)
                .map(Line::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_VIEW)
                && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.CONTRACT_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Parâmetros de faturamento inválidos.");
    }

    private record Plan(List<Line> targetLines, int total, int beforeTarget) { }

    public enum LineStatus { GENERATED, PENDING }

    public record Line(
            UUID contractId,
            UUID occurrenceId,
            boolean financialEntryLinked,
            UUID businessPartnerId,
            String businessPartnerName,
            ContractDirection direction,
            String description,
            int billingPeriodMonths,
            LocalDate dueDate,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount,
            LineStatus status) {
    }

    public record Report(
            String competence,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal generatedIncome,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal generatedExpense,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal pendingIncome,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal pendingExpense,
            int pendingThroughCompetence,
            int pendingBeforeCompetence,
            PagedResponse<Line> contracts) {
    }

    public record Generation(String targetCompetence, int created, int createdBeforeTarget) { }
}
