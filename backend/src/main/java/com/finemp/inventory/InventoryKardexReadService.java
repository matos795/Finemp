package com.finemp.inventory;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kardex parcial (#751): projeção somente leitura sobre {@link InventoryAdjustment}.
 *
 * <p>Saldo e custo de cada linha vêm do {@link InventoryValuationCalculator#trace(List)}
 * aplicado ao histórico completo do produto, por isso o filtro de período não altera o
 * saldo histórico da linha. A exibição é do estado mais recente para o mais antigo:
 * data decrescente e, no mesmo dia, o inverso da ordem de valoração F22/F23.</p>
 */
@Service
@Transactional(readOnly = true)
public class InventoryKardexReadService {

    static final List<String> COVERAGE = List.of("MANUAL_ADJUSTMENTS");

    private final InventoryAdjustmentRepository adjustments;
    private final InventoryProductRepository products;
    private final CompanyPermissionAuthorizationService permissions;

    public InventoryKardexReadService(
            InventoryAdjustmentRepository adjustments,
            InventoryProductRepository products,
            CompanyPermissionAuthorizationService permissions) {
        this.adjustments = adjustments;
        this.products = products;
        this.permissions = permissions;
    }

    public InventoryKardexResponse read(
            UUID actor,
            UUID companyId,
            UUID productId,
            LocalDate from,
            LocalDate to,
            InventoryKardexOrigin origin,
            int page,
            int size) {

        requireRead(actor, companyId);
        if (page < 0 || size < 1 || size > 100 || from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Parâmetros do Kardex inválidos.");
        }
        if (productId != null && products.findByIdAndCompanyId(productId, companyId).isEmpty()) {
            throw new SaasResourceNotFoundException("Produto de estoque");
        }

        var byProduct = new LinkedHashMap<UUID, List<InventoryAdjustment>>();
        for (var adjustment : adjustments.findKardexHistory(companyId, productId)) {
            byProduct.computeIfAbsent(adjustment.getProduct().getId(), ignored -> new ArrayList<>())
                    .add(adjustment);
        }

        var lines = new ArrayList<Line>();
        InventoryValuationCalculator.Result productResult = null;
        for (var history : byProduct.values()) {
            var movements = history.stream()
                    .map(item -> new InventoryValuationCalculator.Movement(
                            item.getAdjustmentDate(),
                            item.getQuantityDelta(),
                            item.getUnitCost()))
                    .toList();
            var trace = InventoryValuationCalculator.trace(movements);
            productResult = trace.result();

            for (int position = 0; position < trace.steps().size(); position++) {
                var step = trace.steps().get(position);
                lines.add(new Line(history.get(step.originalIndex()), step, position));
            }
        }

        // MANUAL_ADJUSTMENT é a única origem: filtrar por ela não remove linhas.
        var filtered = lines.stream()
                .filter(line -> from == null || !line.adjustment().getAdjustmentDate().isBefore(from))
                .filter(line -> to == null || !line.adjustment().getAdjustmentDate().isAfter(to))
                .sorted(DISPLAY_ORDER)
                .toList();

        InventoryKardexResponse.Summary summary = null;
        if (productId != null) {
            summary = summary(productResult, filtered);
        }

        int fromIndex = (int) Math.min((long) page * size, filtered.size());
        int toIndex = Math.min(fromIndex + size, filtered.size());
        var items = filtered.subList(fromIndex, toIndex).stream().map(InventoryKardexReadService::row).toList();
        int totalPages = (filtered.size() + size - 1) / size;

        return new InventoryKardexResponse(
                true, COVERAGE, summary, items, page, size, filtered.size(), totalPages);
    }

    private static final Comparator<Line> DISPLAY_ORDER = Comparator
            .comparing((Line line) -> line.adjustment().getAdjustmentDate(), Comparator.reverseOrder())
            .thenComparing(line -> line.adjustment().getProduct().getDescription())
            .thenComparing(line -> line.adjustment().getProduct().getId())
            .thenComparing(Line::position, Comparator.reverseOrder());

    private static InventoryKardexResponse.Summary summary(
            InventoryValuationCalculator.Result result,
            List<Line> filtered) {

        BigDecimal inbound = BigDecimal.ZERO;
        BigDecimal outbound = BigDecimal.ZERO;
        int inboundMovements = 0;
        int outboundMovements = 0;
        for (var line : filtered) {
            var delta = line.adjustment().getQuantityDelta();
            if (delta.signum() > 0) {
                inbound = inbound.add(delta);
                inboundMovements++;
            } else if (delta.signum() < 0) {
                outbound = outbound.add(delta.negate());
                outboundMovements++;
            }
        }

        BigDecimal balance = result == null ? BigDecimal.ZERO : result.quantity();
        BigDecimal average = result == null ? BigDecimal.ZERO : result.averageUnitCost();
        return new InventoryKardexResponse.Summary(
                quantity(balance),
                cost(average),
                quantity(inbound),
                quantity(outbound),
                inboundMovements,
                outboundMovements);
    }

    private static InventoryKardexResponse.Row row(Line line) {
        var adjustment = line.adjustment();
        var product = adjustment.getProduct();
        var delta = adjustment.getQuantityDelta();
        return new InventoryKardexResponse.Row(
                adjustment.getId(),
                product.getId(),
                product.getSku(),
                product.getDescription(),
                product.getUnit(),
                adjustment.getAdjustmentDate(),
                InventoryKardexOrigin.MANUAL_ADJUSTMENT,
                adjustment.getType(),
                adjustment.getReason(),
                adjustment.getNote(),
                delta.signum() > 0 ? quantity(delta) : null,
                delta.signum() < 0 ? quantity(delta.negate()) : null,
                quantity(line.step().quantityAfter()),
                cost(line.step().appliedUnitCost()),
                cost(line.step().averageUnitCostAfter()),
                adjustment.getVersion());
    }

    private static String quantity(BigDecimal value) {
        // Quantidades têm no máximo 3 casas (NUMERIC(19,3)); setScale só completa zeros.
        return value.setScale(3, RoundingMode.UNNECESSARY).toPlainString();
    }

    /**
     * Custo apresentado com 4 casas (escala de unit_cost). Custos informados já têm 4 casas;
     * a média ponderada (DECIMAL128) é arredondada só para exibição, HALF_UP.
     */
    private static String cost(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_VIEW)
                && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private record Line(
            InventoryAdjustment adjustment,
            InventoryValuationCalculator.Step step,
            int position) {
    }
}
