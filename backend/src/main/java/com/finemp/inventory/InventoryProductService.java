package com.finemp.inventory;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class InventoryProductService {

    private final InventoryProductRepository products;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final InventoryAdjustmentService adjustments;

    public InventoryProductService(
            InventoryProductRepository products,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            InventoryAdjustmentService adjustments) {
        this.products = products;
        this.companies = companies;
        this.permissions = permissions;
        this.adjustments = adjustments;
    }

    public PagedResponse<InventoryProductResponse> list(
            UUID actor,
            UUID companyId,
            String search,
            Boolean active,
            int page,
            int size) {

        requireRead(actor, companyId);
        if (page < 0 || size < 1 || size > 100 || search != null && search.length() > 120) {
            throw invalid();
        }

        var pageable = PageRequest.of(
                page,
                size,
                Sort.by("description").ascending().and(Sort.by("id")));

        return PagedResponse.from(
                products.search(companyId, search == null ? "" : search.trim(), active, pageable),
                InventoryProductResponse::from);
    }

    public InventoryProductResponse find(UUID actor, UUID companyId, UUID productId) {
        requireRead(actor, companyId);
        return InventoryProductResponse.from(owned(companyId, productId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryProductResponse create(UUID actor, UUID companyId, InventoryProductRequest request) {
        Company company = writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() != null) throw invalid();

        var values = validateCreateRequest(request);
        var initialStock = request.initialStock();

        checkSku(companyId, values.sku(), null);
        var product = products.saveAndFlush(new InventoryProduct(company, values));

        if (initialStock != null) {
            // Mesmo serviço e mesmas regras de qualquer ajuste manual (#741): escala, custo > 0,
            // lock do produto e histórico. Qualquer falha reverte também o produto (mesma transação).
            adjustments.create(actor, companyId, new InventoryAdjustmentRequest(
                    product.getId(),
                    InventoryAdjustmentType.INBOUND,
                    initialStock.date(),
                    initialStock.quantity(),
                    null,
                    initialStock.unitCost(),
                    InventoryInitialStockRequest.ADJUSTMENT_REASON,
                    null,
                    null));
        }

        return InventoryProductResponse.from(product);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryProductResponse update(
            UUID actor,
            UUID companyId,
            UUID productId,
            InventoryProductRequest request) {

        writeOwner(actor, companyId);
        if (request == null
                || request.expectedVersion() == null
                || request.expectedVersion() < 0
                || request.initialStock() != null) {
            // Saldo não é editado pelo cadastro: use Ajuste / inventário.
            throw invalid();
        }

        InventoryProduct product = owned(companyId, productId);
        requireVersion(product, request.expectedVersion());

        var values = values(request);
        checkSku(companyId, values.sku(), productId);
        product.replace(values);
        products.flush();
        return InventoryProductResponse.from(product);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryProductResponse deactivate(
            UUID actor,
            UUID companyId,
            UUID productId,
            long expectedVersion) {

        writeOwner(actor, companyId);
        if (expectedVersion < 0) throw invalid();

        InventoryProduct product = owned(companyId, productId);
        requireVersion(product, expectedVersion);
        product.deactivate();
        products.flush();
        return InventoryProductResponse.from(product);
    }

    InventoryProductValues validateCreateRequest(InventoryProductRequest request) {
        if (request == null || request.expectedVersion() != null) throw invalid();

        var values = values(request);
        var initialStock = request.initialStock();
        if (initialStock != null) {
            if (initialStock.quantity() == null
                    || initialStock.unitCost() == null
                    || initialStock.date() == null
                    || initialStock.quantity().isBlank()
                    || initialStock.unitCost().isBlank()) {
                throw invalid();
            }
            InventoryAdjustmentService.validateInitialStockValues(
                    initialStock.quantity(),
                    initialStock.unitCost());
        }
        return values;
    }

    private InventoryProductValues values(InventoryProductRequest request) {
        try {
            String description = request.description() == null ? "" : request.description().trim();
            String unit = request.unit() == null ? "" : request.unit().trim();
            BigDecimal salePrice = decimal(request.salePrice(), 2);
            BigDecimal minimumQuantity = decimal(request.minimumQuantity(), 3);

            String sku = text(request.sku());
            String ncm = text(request.ncm());
            String ean = text(request.ean());

            if (description.length() < 2
                    || description.length() > 150
                    || unit.isEmpty()
                    || unit.length() > 10
                    || sku != null && sku.length() > 40
                    || ncm != null && ncm.length() > 10
                    || ean != null && ean.length() > 14
                    || salePrice.signum() < 0
                    || minimumQuantity.signum() < 0) {
                throw invalid();
            }

            return new InventoryProductValues(
                    sku,
                    description,
                    unit,
                    salePrice,
                    minimumQuantity,
                    ncm,
                    ean);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw invalid();
        }
    }

    private Company writeOwner(UUID actor, UUID companyId) {
        requireManage(actor, companyId);
        Company company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);
        return company;
    }

    private InventoryProduct owned(UUID companyId, UUID productId) {
        return products.findByIdAndCompanyId(productId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Produto de estoque"));
    }

    private void requireVersion(InventoryProduct product, long expectedVersion) {
        if (product.getVersion() != expectedVersion) {
            throw new InventoryProductConflictException(
                    InventoryProductConflictException.Reason.STALE_VERSION);
        }
    }

    private void checkSku(UUID companyId, String sku, UUID excludeId) {
        if (sku != null && products.existsSku(companyId, sku, excludeId)) {
            throw new InventoryProductConflictException(
                    InventoryProductConflictException.Reason.DUPLICATE_SKU);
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
        return new IllegalArgumentException("Parâmetros de produto de estoque inválidos.");
    }
}
