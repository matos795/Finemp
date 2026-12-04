package com.finemp.inventory;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class InventoryProductImportService {

    private static final int MAX_ROWS = 1000;

    private final InventoryProductRepository products;
    private final InventoryProductService productService;
    private final CompanyPermissionAuthorizationService permissions;

    public InventoryProductImportService(
            InventoryProductRepository products,
            InventoryProductService productService,
            CompanyPermissionAuthorizationService permissions) {
        this.products = products;
        this.productService = productService;
        this.permissions = permissions;
    }

    public InventoryProductImportPreview preview(
            UUID actor,
            UUID companyId,
            InventoryProductImportRequest request) {
        requireRead(actor, companyId);
        return inspect(companyId, request);
    }

    public InventoryProductImportApplyResult apply(
            UUID actor,
            UUID companyId,
            InventoryProductImportRequest request) {
        requireManage(actor, companyId);
        InventoryProductImportPreview preview = inspect(companyId, request);
        if (preview.invalid() > 0) throw invalid();

        int created = 0;
        int alreadyExists = 0;

        for (int index = 0; index < request.rows().size(); index++) {
            InventoryProductImportStatus status = preview.rows().get(index).status();
            if (status == InventoryProductImportStatus.ALREADY_EXISTS) {
                alreadyExists++;
                continue;
            }
            if (status != InventoryProductImportStatus.READY) throw invalid();

            InventoryProductImportRow row = request.rows().get(index);
            try {
                productService.create(actor, companyId, row.toRequest());
                created++;
            } catch (InventoryProductConflictException exception) {
                if (exception.reason() == InventoryProductConflictException.Reason.DUPLICATE_SKU) {
                    alreadyExists++;
                    continue;
                }
                throw exception;
            }
        }

        return new InventoryProductImportApplyResult(created, alreadyExists);
    }

    private InventoryProductImportPreview inspect(
            UUID companyId,
            InventoryProductImportRequest request) {
        if (request == null
                || request.rows() == null
                || request.rows().isEmpty()
                || request.rows().size() > MAX_ROWS) {
            throw invalid();
        }

        var base = new ArrayList<InventoryProductImportStatus>(request.rows().size());
        var normalizedSkus = new ArrayList<String>(request.rows().size());
        Map<String, Integer> counts = new HashMap<>();

        for (InventoryProductImportRow row : request.rows()) {
            InventoryProductImportStatus status = InventoryProductImportStatus.READY;
            String normalizedSku = null;

            if (row == null || row.sku() == null || row.sku().trim().isEmpty()) {
                status = InventoryProductImportStatus.INVALID_ROW;
            } else {
                normalizedSku = normalizeSku(row.sku());
                try {
                    productService.validateCreateRequest(row.toRequest());
                } catch (IllegalArgumentException exception) {
                    status = InventoryProductImportStatus.INVALID_ROW;
                }
            }

            base.add(status);
            normalizedSkus.add(normalizedSku);
            if (status == InventoryProductImportStatus.READY) {
                counts.merge(normalizedSku, 1, Integer::sum);
            }
        }

        int ready = 0;
        int existing = 0;
        int invalid = 0;
        var rows = new ArrayList<InventoryProductImportPreview.Row>(request.rows().size());

        for (int index = 0; index < request.rows().size(); index++) {
            InventoryProductImportRow row = request.rows().get(index);
            InventoryProductImportStatus status = base.get(index);
            String normalizedSku = normalizedSkus.get(index);

            if (status == InventoryProductImportStatus.READY
                    && counts.getOrDefault(normalizedSku, 0) > 1) {
                status = InventoryProductImportStatus.CONFLICTING_DUPLICATE;
            } else if (status == InventoryProductImportStatus.READY
                    && products.existsSku(companyId, row.sku().trim(), null)) {
                status = InventoryProductImportStatus.ALREADY_EXISTS;
            }

            switch (status) {
                case READY -> ready++;
                case ALREADY_EXISTS -> existing++;
                default -> invalid++;
            }

            rows.add(new InventoryProductImportPreview.Row(
                    index + 2,
                    safe(row == null ? null : row.sku(), 40),
                    safe(row == null ? null : row.description(), 150),
                    status));
        }

        return new InventoryProductImportPreview(
                ready,
                existing,
                invalid,
                java.util.List.copyOf(rows));
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_VIEW)
                    && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.INVENTORY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toLowerCase(Locale.ROOT);
    }

    private static String safe(String value, int max) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Importação de produtos de estoque inválida.");
    }
}
