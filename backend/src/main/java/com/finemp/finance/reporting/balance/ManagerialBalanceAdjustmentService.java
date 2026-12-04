package com.finemp.finance.reporting.balance;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ManagerialBalanceAdjustmentService {

    private final ManagerialBalanceAdjustmentRepository adjustments;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;

    public ManagerialBalanceAdjustmentService(
            ManagerialBalanceAdjustmentRepository adjustments,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions) {
        this.adjustments = adjustments;
        this.companies = companies;
        this.permissions = permissions;
    }

    public List<ManagerialBalanceAdjustmentResponse> list(
            UUID actor,
            UUID companyId,
            Boolean active,
            LocalDate asOf) {
        requireRead(actor, companyId);

        var rows = active == null
                ? adjustments.findAllByCompanyIdOrderByValidFromDescDescriptionAscIdAsc(companyId)
                : adjustments.findAllByCompanyIdAndActiveOrderByValidFromDescDescriptionAscIdAsc(
                        companyId, active);

        return rows.stream()
                .filter(item -> asOf == null || item.isEffectiveAt(asOf))
                .map(ManagerialBalanceAdjustmentResponse::from)
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagerialBalanceAdjustmentResponse create(
            UUID actor,
            UUID companyId,
            ManagerialBalanceAdjustmentRequest request) {
        Company company = writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() != null) throw invalid();

        var adjustment = new ManagerialBalanceAdjustment(
                company,
                request.description(),
                request.group(),
                amount(request.amount()),
                request.validFrom(),
                request.validUntil());

        adjustments.saveAndFlush(adjustment);
        return ManagerialBalanceAdjustmentResponse.from(adjustment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagerialBalanceAdjustmentResponse update(
            UUID actor,
            UUID companyId,
            UUID adjustmentId,
            ManagerialBalanceAdjustmentRequest request) {
        writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0) {
            throw invalid();
        }

        var adjustment = owned(companyId, adjustmentId);
        requireVersion(adjustment, request.expectedVersion());
        adjustment.replace(
                request.description(),
                request.group(),
                amount(request.amount()),
                request.validFrom(),
                request.validUntil());
        adjustments.flush();
        return ManagerialBalanceAdjustmentResponse.from(adjustment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagerialBalanceAdjustmentResponse setActive(
            UUID actor,
            UUID companyId,
            UUID adjustmentId,
            long expectedVersion,
            boolean active) {
        writeOwner(actor, companyId);
        if (expectedVersion < 0) throw invalid();

        var adjustment = owned(companyId, adjustmentId);
        requireVersion(adjustment, expectedVersion);
        if (active) adjustment.activate(); else adjustment.deactivate();
        adjustments.flush();
        return ManagerialBalanceAdjustmentResponse.from(adjustment);
    }

    private ManagerialBalanceAdjustment owned(UUID companyId, UUID adjustmentId) {
        return adjustments.findByIdAndCompanyId(adjustmentId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException(
                        "Complemento patrimonial gerencial"));
    }

    private Company writeOwner(UUID actor, UUID companyId) {
        requireManage(actor, companyId);
        var company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);
        return company;
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.BALANCE_SHEET_VIEW)
                && !permissions.hasFreshPermission(
                        actor, companyId, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(
                actor, companyId, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void requireVersion(
            ManagerialBalanceAdjustment adjustment,
            long expectedVersion) {
        if (adjustment.getVersion() != expectedVersion) {
            throw new ManagerialBalanceAdjustmentConflictException(
                    ManagerialBalanceAdjustmentConflictException.Reason.STALE_VERSION);
        }
    }

    private static BigDecimal amount(String raw) {
        try {
            if (raw == null || !raw.matches("\\d{1,17}(?:\\.\\d{1,2})?")) throw invalid();
            var value = new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY);
            if (value.signum() <= 0) throw invalid();
            return value;
        } catch (NumberFormatException | ArithmeticException exception) {
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Complemento patrimonial gerencial inválido.");
    }
}
