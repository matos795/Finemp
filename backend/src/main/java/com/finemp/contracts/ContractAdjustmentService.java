package com.finemp.contracts;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aplica reajustes e expõe o histórico (#810).
 *
 * <p>Data do reajuste = último reajuste + 12 meses, ou início do contrato + 12 meses
 * (referência {@code proximaData} sem {@code proxReaj} editável). Não atualiza cobranças
 * já geradas nem em aberto ({@code rjAtu} é PONTO ABERTO).</p>
 */
@Service
@Transactional(readOnly = true)
public class ContractAdjustmentService {

    private static final String PERCENT_PATTERN = "-?\\d{1,3}(?:\\.\\d{1,4})?";

    private final ContractRepository contracts;
    private final ContractAdjustmentRepository adjustments;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final Clock clock;
    private final EntityManager entityManager;

    public ContractAdjustmentService(
            ContractRepository contracts,
            ContractAdjustmentRepository adjustments,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            Clock clock,
            EntityManager entityManager) {
        this.entityManager = entityManager;
        this.contracts = contracts;
        this.adjustments = adjustments;
        this.companies = companies;
        this.permissions = permissions;
        this.clock = clock;
    }

    public List<ContractAdjustmentResponse> history(UUID actor, UUID companyId, UUID contractId) {
        requireRead(actor, companyId);
        owned(companyId, contractId);
        return adjustments.history(companyId, contractId).stream()
                .map(ContractAdjustmentResponse::from)
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ContractAdjustmentResponse apply(
            UUID actor,
            UUID companyId,
            UUID contractId,
            ContractAdjustmentRequest request) {

        requireManage(actor, companyId);
        companies.findLockedById(companyId).orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0
                || request.percent() == null || !request.percent().trim().matches(PERCENT_PATTERN)) {
            throw invalid();
        }

        Contract contract = owned(companyId, contractId);
        if (contract.getVersion() != request.expectedVersion()) throw new ContractConflictException();

        BigDecimal requested = new BigDecimal(request.percent().trim());
        boolean negativeConfirmed = Boolean.TRUE.equals(request.negativeConfirmed());
        BigDecimal from = contract.getValues().monthlyAmount();
        BigDecimal to = ContractEffectiveAmountResolver.adjustedAmount(from, requested, negativeConfirmed);
        BigDecimal stored = requested.signum() < 0 && !negativeConfirmed ? BigDecimal.ZERO : requested;

        var history = adjustments.history(companyId, contractId);
        LocalDate base = history.isEmpty()
                ? contract.getValues().startDate()
                : history.get(history.size() - 1).getAdjustmentDate();
        LocalDate date = ContractEffectiveAmountResolver.nextAdjustmentDate(base);

        var adjustment = adjustments.saveAndFlush(new ContractAdjustment(
                companyId,
                contractId,
                date,
                request.indexType(),
                stored.setScale(4),
                from,
                to,
                clock.instant(),
                actor));
        if (to.compareTo(from) != 0) {
            contract.applyAdjustedAmount(to);
        } else {
            // Reajuste de 0% não suja o contrato, mas o histórico mudou: a versão também muda.
            entityManager.lock(contract, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        }
        contracts.flush();
        return ContractAdjustmentResponse.from(adjustment);
    }

    private Contract owned(UUID companyId, UUID contractId) {
        return contracts.findByIdAndCompanyId(contractId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Contrato"));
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
        return new IllegalArgumentException("Parâmetros de reajuste inválidos.");
    }
}
