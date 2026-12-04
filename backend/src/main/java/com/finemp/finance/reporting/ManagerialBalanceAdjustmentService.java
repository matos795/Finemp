package com.finemp.finance.reporting;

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

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");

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

    public List<ManagerialBalanceAdjustmentResponse> list(UUID actor, UUID companyId) {
        requireRead(actor, companyId);
        return adjustments.findAllByCompanyIdOrderByDescriptionAscIdAsc(companyId).stream()
                .map(ManagerialBalanceAdjustmentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ManagerialBalanceAdjustment> activeAt(UUID companyId, LocalDate asOf) {
        if (companyId == null || asOf == null) throw invalid();
        return adjustments.findActiveAt(companyId, asOf);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagerialBalanceAdjustmentResponse create(
            UUID actor,
            UUID companyId,
            ManagerialBalanceAdjustmentRequest request) {
        Company company = writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() != null) throw invalid();

        var saved = adjustments.saveAndFlush(
                new ManagerialBalanceAdjustment(company, values(request)));
        return ManagerialBalanceAdjustmentResponse.from(saved);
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

        var current = owned(companyId, adjustmentId);
        requireVersion(current, request.expectedVersion());
        current.replace(values(request));
        adjustments.flush();
        return ManagerialBalanceAdjustmentResponse.from(current);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagerialBalanceAdjustmentResponse deactivate(
            UUID actor,
            UUID companyId,
            UUID adjustmentId,
            long expectedVersion) {
        writeOwner(actor, companyId);
        if (expectedVersion < 0) throw invalid();

        var current = owned(companyId, adjustmentId);
        requireVersion(current, expectedVersion);
        current.deactivate();
        adjustments.flush();
        return ManagerialBalanceAdjustmentResponse.from(current);
    }

    private Company writeOwner(UUID actor, UUID companyId) {
        requireManage(actor, companyId);
        Company company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);
        return company;
    }

    private ManagerialBalanceAdjustment owned(UUID companyId, UUID adjustmentId) {
        return adjustments.findByIdAndCompanyId(adjustmentId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Complemento patrimonial"));
    }

    private ManagerialBalanceAdjustment.Values values(ManagerialBalanceAdjustmentRequest request) {
        try {
            String description = request.description() == null ? "" : request.description().trim();
            BigDecimal amount = decimal(request.amount());
            LocalDate from = request.validFrom();
            LocalDate until = request.validUntil();

            if (request.group() == null
                    || description.length() < 2
                    || description.length() > 160
                    || from == null
                    || until != null && until.isBefore(from)) {
                throw invalid();
            }

            return new ManagerialBalanceAdjustment.Values(
                    request.group(),
                    description,
                    amount,
                    from,
                    until);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw invalid();
        }
    }

    private static BigDecimal decimal(String raw) {
        if (raw == null || !raw.matches("\\d+(?:\\.\\d{1,2})?")) throw invalid();
        var value = new BigDecimal(raw);
        if (value.signum() <= 0 || value.compareTo(MAX_AMOUNT) > 0) throw invalid();
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private void requireVersion(ManagerialBalanceAdjustment row, long expectedVersion) {
        if (row.getVersion() != expectedVersion) {
            throw new ManagerialBalanceAdjustmentConflictException();
        }
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.BALANCE_SHEET_VIEW)
                && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.BALANCE_SHEET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.BALANCE_SHEET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Parâmetros de complemento patrimonial inválidos.");
    }
}
