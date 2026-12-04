package com.finemp.inventory;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.administration.SaasResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class InventoryAdjustmentService {

    private final InventoryAdjustmentRepository adjustments;
    private final InventoryProductRepository products;
    private final CompanyPermissionAuthorizationService permissions;
    private final EntityManager entityManager;

    public InventoryAdjustmentService(
            InventoryAdjustmentRepository adjustments,
            InventoryProductRepository products,
            CompanyPermissionAuthorizationService permissions,
            EntityManager entityManager) {
        this.adjustments = adjustments;
        this.products = products;
        this.permissions = permissions;
        this.entityManager = entityManager;
    }

    public PagedResponse<InventoryAdjustmentResponse> list(
            UUID actor,
            UUID companyId,
            UUID productId,
            LocalDate from,
            LocalDate to,
            int page,
            int size) {

        requireRead(actor, companyId);
        if (page < 0 || size < 1 || size > 100 || from != null && to != null && from.isAfter(to)) {
            throw invalid();
        }

        return PagedResponse.from(
                adjustments.search(
                        companyId,
                        productId,
                        from,
                        to,
                        PageRequest.of(
                                page,
                                size,
                                Sort.by("adjustmentDate").descending()
                                        .and(Sort.by("movementSequence").descending()))),
                InventoryAdjustmentResponse::from);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryAdjustmentResponse create(
            UUID actor,
            UUID companyId,
            InventoryAdjustmentRequest request) {

        requireManage(actor, companyId);
        validateCreateRequest(request);

        InventoryProduct product = lockedProduct(companyId, request.productId());
        requireManage(actor, companyId);
        if (!product.isActive()) {
            throw new InventoryAdjustmentConflictException(
                    InventoryAdjustmentConflictException.Reason.INACTIVE_PRODUCT);
        }

        var resolved = resolveValues(companyId, product.getId(), null, Long.MAX_VALUE, request);
        var adjustment = adjustments.saveAndFlush(new InventoryAdjustment(
                product.getCompany(),
                product,
                request.adjustmentDate(),
                request.type(),
                resolved.quantityDelta(),
                resolved.unitCost(),
                resolved.reason(),
                resolved.note()));
        entityManager.refresh(adjustment);

        validateHistory(companyId, product.getId());
        return InventoryAdjustmentResponse.from(adjustment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryAdjustmentResponse update(
            UUID actor,
            UUID companyId,
            UUID adjustmentId,
            InventoryAdjustmentRequest request) {

        requireManage(actor, companyId);
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0) {
            throw invalid();
        }

        InventoryAdjustment initial = ownedAdjustment(companyId, adjustmentId);
        InventoryProduct product = lockedProduct(companyId, initial.getProduct().getId());
        requireManage(actor, companyId);

        InventoryAdjustment adjustment = adjustments.findLockedByIdAndCompanyId(adjustmentId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Ajuste de estoque"));

        if (!adjustment.getProduct().getId().equals(request.productId())) throw invalid();
        requireVersion(adjustment, request.expectedVersion());

        var resolved = resolveValues(
                companyId,
                product.getId(),
                adjustment.getId(),
                adjustment.getMovementSequence(),
                request);

        adjustment.replace(
                request.adjustmentDate(),
                request.type(),
                resolved.quantityDelta(),
                resolved.unitCost(),
                resolved.reason(),
                resolved.note());
        adjustments.flush();

        validateHistory(companyId, product.getId());
        return InventoryAdjustmentResponse.from(adjustment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(
            UUID actor,
            UUID companyId,
            UUID adjustmentId,
            long expectedVersion) {

        requireManage(actor, companyId);
        if (expectedVersion < 0) throw invalid();

        InventoryAdjustment initial = ownedAdjustment(companyId, adjustmentId);
        InventoryProduct product = lockedProduct(companyId, initial.getProduct().getId());
        requireManage(actor, companyId);

        InventoryAdjustment adjustment = adjustments.findLockedByIdAndCompanyId(adjustmentId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Ajuste de estoque"));
        requireVersion(adjustment, expectedVersion);

        adjustments.delete(adjustment);
        adjustments.flush();
        validateHistory(companyId, product.getId());
    }

    private ResolvedValues resolveValues(
            UUID companyId,
            UUID productId,
            UUID excludedAdjustmentId,
            long sequence,
            InventoryAdjustmentRequest request) {

        if (request == null || request.type() == null || request.adjustmentDate() == null) throw invalid();

        String reason = request.reason() == null ? "" : request.reason().trim();
        String note = text(request.note());
        if (reason.length() < 2 || reason.length() > 120) throw invalid();

        List<InventoryAdjustment> history = adjustments.findHistory(companyId, productId);

        return switch (request.type()) {
            case INBOUND -> {
                if (request.countedQuantity() != null) throw invalid();
                BigDecimal quantity = positive(request.quantity(), 3);
                BigDecimal unitCost = nullablePositive(request.unitCost(), 4);
                if (unitCost == null) {
                    BigDecimal priorAverage = valuationBefore(
                            history,
                            excludedAdjustmentId,
                            request.adjustmentDate(),
                            sequence).averageUnitCost();
                    if (priorAverage.signum() <= 0) throw invalid();
                }
                yield new ResolvedValues(quantity, unitCost, reason, note);
            }
            case OUTBOUND -> {
                if (request.countedQuantity() != null || request.unitCost() != null) throw invalid();
                BigDecimal quantity = positive(request.quantity(), 3);
                yield new ResolvedValues(quantity.negate(), null, reason, note);
            }
            case COUNT -> {
                if (request.quantity() != null || request.unitCost() != null) throw invalid();
                BigDecimal counted = nonNegative(request.countedQuantity(), 3);
                BigDecimal prior = balanceBefore(
                        history,
                        excludedAdjustmentId,
                        request.adjustmentDate(),
                        sequence);
                yield new ResolvedValues(counted.subtract(prior), null, reason, note);
            }
        };
    }

    private static BigDecimal balanceBefore(
            List<InventoryAdjustment> history,
            UUID excludedAdjustmentId,
            LocalDate date,
            long sequence) {

        BigDecimal balance = BigDecimal.ZERO;
        for (var item : history) {
            if (item.getId().equals(excludedAdjustmentId)) continue;
            if (item.getAdjustmentDate().isBefore(date)
                    || item.getAdjustmentDate().equals(date)
                    && item.getMovementSequence() < sequence) {
                balance = balance.add(item.getQuantityDelta());
            }
        }
        return balance;
    }

    private static InventoryValuationCalculator.Result valuationBefore(
            List<InventoryAdjustment> history,
            UUID excludedAdjustmentId,
            LocalDate date,
            long sequence) {

        var movements = new ArrayList<InventoryValuationCalculator.Movement>();
        for (var item : history) {
            if (item.getId().equals(excludedAdjustmentId)) continue;
            if (item.getAdjustmentDate().isBefore(date)
                    || item.getAdjustmentDate().equals(date)
                    && item.getMovementSequence() < sequence) {
                movements.add(new InventoryValuationCalculator.Movement(
                        item.getAdjustmentDate(),
                        item.getQuantityDelta(),
                        item.getUnitCost()));
            }
        }
        return InventoryValuationCalculator.calculate(movements);
    }

    private void validateHistory(UUID companyId, UUID productId) {
        List<InventoryAdjustment> history = adjustments.findHistory(companyId, productId);
        BigDecimal balance = BigDecimal.ZERO;

        for (var item : history) {
            if (item.getType() == InventoryAdjustmentType.INBOUND && item.getUnitCost() == null) {
                BigDecimal priorAverage = valuationBefore(
                        history,
                        null,
                        item.getAdjustmentDate(),
                        item.getMovementSequence()).averageUnitCost();
                if (priorAverage.signum() <= 0) {
                    throw new InventoryAdjustmentConflictException(
                            InventoryAdjustmentConflictException.Reason.COST_HISTORY_INVALID);
                }
            }

            balance = balance.add(item.getQuantityDelta());
            if (balance.signum() < 0) {
                throw new InventoryAdjustmentConflictException(
                        InventoryAdjustmentConflictException.Reason.NEGATIVE_HISTORY);
            }
        }
    }

    private InventoryProduct lockedProduct(UUID companyId, UUID productId) {
        return products.findLockedByIdAndCompanyId(productId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Produto de estoque"));
    }

    private InventoryAdjustment ownedAdjustment(UUID companyId, UUID adjustmentId) {
        return adjustments.findByIdAndCompanyId(adjustmentId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Ajuste de estoque"));
    }

    private void requireVersion(InventoryAdjustment adjustment, long expectedVersion) {
        if (adjustment.getVersion() != expectedVersion) {
            throw new InventoryAdjustmentConflictException(
                    InventoryAdjustmentConflictException.Reason.STALE_VERSION);
        }
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_VIEW)
                && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void validateCreateRequest(InventoryAdjustmentRequest request) {
        if (request == null || request.expectedVersion() != null || request.productId() == null) throw invalid();
    }

    static void validateInitialStockValues(String quantity, String unitCost) {
        positive(quantity, 3);
        positive(unitCost, 4);
    }

    private static BigDecimal positive(String raw, int scale) {
        BigDecimal value = decimal(raw, scale);
        if (value.signum() <= 0) throw invalid();
        return value;
    }

    private static BigDecimal nonNegative(String raw, int scale) {
        BigDecimal value = decimal(raw, scale);
        if (value.signum() < 0) throw invalid();
        return value;
    }

    private static BigDecimal nullablePositive(String raw, int scale) {
        if (raw == null || raw.isBlank()) return null;
        return positive(raw, scale);
    }

    /** Colunas NUMERIC(19, scale): até 19 - scale dígitos inteiros (#769). */
    private static final int COLUMN_PRECISION = 19;

    private static BigDecimal decimal(String raw, int scale) {
        if (raw == null || !raw.matches("\\d+(?:\\.\\d{1," + scale + "})?")) throw invalid();
        BigDecimal value = new BigDecimal(raw).setScale(scale, RoundingMode.UNNECESSARY);
        if (value.precision() - value.scale() > COLUMN_PRECISION - scale) throw invalid();
        return value;
    }

    private static String text(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        return value.trim();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Parâmetros de ajuste de estoque inválidos.");
    }

    private record ResolvedValues(
            BigDecimal quantityDelta,
            BigDecimal unitCost,
            String reason,
            String note) {
    }
}
