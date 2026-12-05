package com.finemp.assets;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.center.ResultCenter;
import com.finemp.finance.center.ResultCenterRepository;
import com.finemp.finance.partner.BusinessPartner;
import com.finemp.finance.partner.BusinessPartnerRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AssetService {

    private final AssetRepository assets;
    private final AssetDisposalRepository disposals;
    private final AssetMaintenanceRepository maintenances;
    private final CompanyRepository companies;
    private final BusinessPartnerRepository partners;
    private final ResultCenterRepository centers;
    private final CompanyPermissionAuthorizationService permissions;
    private final AssetHistoricalPositionReadService historicalPosition;
    private final Clock clock;

    public AssetService(
            AssetRepository assets,
            AssetDisposalRepository disposals,
            AssetMaintenanceRepository maintenances,
            CompanyRepository companies,
            BusinessPartnerRepository partners,
            ResultCenterRepository centers,
            CompanyPermissionAuthorizationService permissions,
            AssetHistoricalPositionReadService historicalPosition,
            Clock clock) {
        this.assets = assets;
        this.disposals = disposals;
        this.maintenances = maintenances;
        this.companies = companies;
        this.partners = partners;
        this.centers = centers;
        this.permissions = permissions;
        this.historicalPosition = historicalPosition;
        this.clock = clock;
    }

    public PagedResponse<AssetResponse> list(
            UUID actor,
            UUID companyId,
            String search,
            AssetStatus status,
            AssetCategory category,
            int page,
            int size) {

        requireRead(actor, companyId);
        if (page < 0 || size < 1 || size > 100 || search != null && search.length() > 120) {
            throw invalid();
        }

        LocalDate today = LocalDate.now(clock);
        var pageable = PageRequest.of(
                page,
                size,
                Sort.by("acquisitionDate").descending().and(Sort.by("id")));

        var result = assets.search(
                companyId,
                search == null ? "" : search.trim(),
                status,
                category,
                pageable);
        Map<UUID, AssetDisposal> active = activeDisposals(
                companyId,
                result.getContent().stream().map(Asset::getId).toList());

        return PagedResponse.from(
                result,
                asset -> AssetResponse.from(asset, active.get(asset.getId()), today));
    }

    public AssetResponse find(UUID actor, UUID companyId, UUID assetId) {
        requireRead(actor, companyId);
        Asset asset = owned(companyId, assetId);
        return AssetResponse.from(
                asset,
                disposals.findActive(companyId, assetId).orElse(null),
                LocalDate.now(clock));
    }

    /**
     * Posição patrimonial em {@code asOf} (padrão: hoje).
     *
     * <p>A autorização de Bens continua aqui; a regra histórica é compartilhada pelo
     * {@link AssetHistoricalPositionReadService}, também usado por relatórios agregados.
     */
    public AssetSummaryResponse summary(UUID actor, UUID companyId, LocalDate requestedAsOf) {
        requireRead(actor, companyId);
        LocalDate asOf = requestedAsOf == null ? LocalDate.now(clock) : requestedAsOf;
        var position = historicalPosition.read(companyId, asOf);

        return new AssetSummaryResponse(
                position.activeCount(),
                money(position.acquisitionValue()),
                money(position.bookValue()),
                money(position.monthlyDepreciation()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetResponse create(UUID actor, UUID companyId, AssetRequest request) {
        Company company = writeOwner(actor, companyId);
        AssetValues values = validateCreateRequest(companyId, request);
        checkTag(companyId, values.assetTag(), null);

        return AssetResponse.from(
                assets.saveAndFlush(new Asset(company, values)),
                LocalDate.now(clock));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetResponse update(
            UUID actor,
            UUID companyId,
            UUID assetId,
            AssetRequest request) {

        writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0) {
            throw invalid();
        }

        Asset asset = lockedAsset(companyId, assetId);
        if (asset.getVersion() != request.expectedVersion()) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }
        if (asset.getStatus() == AssetStatus.DISPOSED) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }

        AssetValues values = values(companyId, request);
        checkTag(companyId, values.assetTag(), assetId);
        if (values.acquisitionDate().isAfter(asset.getAcquisitionDate())
                && maintenances.existsByCompanyIdAndAssetIdAndMaintenanceDateBefore(
                        companyId, assetId, values.acquisitionDate())) {
            throw new AssetConflictException(
                    AssetConflictException.Reason.MAINTENANCE_BEFORE_ACQUISITION);
        }

        asset.replace(values);
        assets.flush();
        return AssetResponse.from(asset, LocalDate.now(clock));
    }

    /**
     * Baixa/alienação datada (#783). Regras da referência (salvarBaixaBem): data
     * obrigatória e não anterior à aquisição; valor &gt; 0 e comprador só para venda/troca.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetResponse dispose(
            UUID actor,
            UUID companyId,
            UUID assetId,
            AssetDisposalRequest request) {

        writeOwner(actor, companyId);
        if (request == null
                || request.expectedVersion() == null
                || request.expectedVersion() < 0
                || request.disposalDate() == null
                || request.reason() == null) {
            throw invalid();
        }

        Asset asset = owned(companyId, assetId);
        requireVersion(asset, request.expectedVersion());
        if (asset.getStatus() == AssetStatus.DISPOSED
                || disposals.findActive(companyId, assetId).isPresent()) {
            throw new AssetConflictException(AssetConflictException.Reason.ALREADY_DISPOSED);
        }
        if (request.disposalDate().isBefore(asset.getAcquisitionDate())) throw invalid();

        BigDecimal amount;
        BusinessPartner buyer = null;
        if (request.reason().hasConsideration()) {
            amount = money(request.amount(), true);
            if (request.buyerPartnerId() != null) {
                buyer = partners.findByIdAndCompanyId(request.buyerPartnerId(), companyId)
                        .orElseThrow(() -> new SaasResourceNotFoundException("Parceiro comercial"));
            }
        } else {
            if (request.amount() != null && !request.amount().isBlank()
                    || request.buyerPartnerId() != null) {
                throw invalid();
            }
            amount = BigDecimal.ZERO.setScale(2);
        }

        var disposal = disposals.save(new AssetDisposal(
                asset,
                request.disposalDate(),
                request.reason(),
                amount,
                buyer,
                actor,
                Instant.now(clock)));
        asset.markDisposed();
        assets.flush();
        return AssetResponse.from(asset, disposal, LocalDate.now(clock));
    }

    /**
     * Reverte a baixa vigente devolvendo o bem ao uso (desfazerBaixaBem). O fato fica
     * registrado como revertido, com autor e instante, para auditoria.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetResponse reverseDisposal(
            UUID actor,
            UUID companyId,
            UUID assetId,
            AssetDisposalReversalRequest request) {

        writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0) {
            throw invalid();
        }

        Asset asset = owned(companyId, assetId);
        requireVersion(asset, request.expectedVersion());
        AssetDisposal disposal = disposals.findActive(companyId, assetId)
                .filter(ignored -> asset.getStatus() == AssetStatus.DISPOSED)
                .orElseThrow(() -> new AssetConflictException(
                        AssetConflictException.Reason.NOT_DISPOSED));

        disposal.reverse(actor, Instant.now(clock));
        asset.markReturnedToUse();
        assets.flush();
        return AssetResponse.from(asset, null, LocalDate.now(clock));
    }

    private Asset lockedAsset(UUID companyId, UUID assetId) {
        return assets.findLockedByIdAndCompanyId(assetId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Bem patrimonial"));
    }

    private Map<UUID, AssetDisposal> activeDisposals(UUID companyId, List<UUID> assetIds) {
        if (assetIds.isEmpty()) return Map.of();
        Map<UUID, AssetDisposal> result = new HashMap<>();
        for (var disposal : disposals.findActive(companyId, assetIds)) {
            result.put(disposal.getAsset().getId(), disposal);
        }
        return result;
    }

    private static void requireVersion(Asset asset, long expectedVersion) {
        if (asset.getVersion() != expectedVersion) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }
    }

    AssetValues validateCreateRequest(UUID companyId, AssetRequest request) {
        if (request == null || request.expectedVersion() != null) throw invalid();
        return values(companyId, request);
    }

    private AssetValues values(UUID companyId, AssetRequest request) {
        try {
            AssetCategory category = request.category();
            if (category == null || request.acquisitionDate() == null) throw invalid();

            boolean depreciable = request.depreciable() == null
                    ? category.depreciableByDefault()
                    : request.depreciable();

            int life = request.usefulLifeMonths() == null
                    ? category.defaultUsefulLifeMonths()
                    : request.usefulLifeMonths();

            int quantity = request.quantity() == null ? 1 : request.quantity();
            BigDecimal acquisitionValue = money(request.acquisitionValue(), true);
            BigDecimal residual = request.residualPercent() == null
                    || request.residualPercent().isBlank()
                    ? BigDecimal.ZERO.setScale(2)
                    : percent(request.residualPercent());

            String description = request.description() == null ? "" : request.description().trim();
            String assetTag = text(request.assetTag());
            String brandModel = text(request.brandModel());
            String serialNumber = text(request.serialNumber());
            String documentReference = text(request.documentReference());
            String location = text(request.location());
            String responsible = text(request.responsible());
            String notes = text(request.notes());

            if (quantity < 1
                    || life < 0
                    || depreciable && life < 1
                    || residual.signum() < 0
                    || residual.compareTo(new BigDecimal("90")) > 0
                    || description.length() < 2
                    || description.length() > 150
                    || assetTag != null && assetTag.length() > 30
                    || brandModel != null && brandModel.length() > 80
                    || serialNumber != null && serialNumber.length() > 60
                    || documentReference != null && documentReference.length() > 60
                    || location != null && location.length() > 80
                    || responsible != null && responsible.length() > 120
                    || notes != null && notes.length() > 800
                    || request.depreciationStartDate() != null
                    && request.depreciationStartDate().isBefore(request.acquisitionDate())) {
                throw invalid();
            }

            AssetStatus status = request.status() == null
                    ? AssetStatus.IN_USE
                    : request.status();

            if (status == AssetStatus.DISPOSED) {
                throw invalid();
            }

            BusinessPartner partner = request.businessPartnerId() == null
                    ? null
                    : partners.findByIdAndCompanyId(request.businessPartnerId(), companyId)
                            .orElseThrow(() -> new SaasResourceNotFoundException("Parceiro comercial"));

            ResultCenter center = request.resultCenterId() == null
                    ? null
                    : centers.findByIdAndCompanyId(request.resultCenterId(), companyId)
                            .orElseThrow(() -> new SaasResourceNotFoundException("Centro de resultado"));

            return new AssetValues(
                    assetTag,
                    description,
                    category,
                    brandModel,
                    serialNumber,
                    request.acquisitionDate(),
                    acquisitionValue,
                    quantity,
                    partner,
                    documentReference,
                    center,
                    location,
                    responsible,
                    life,
                    residual,
                    depreciable,
                    request.depreciationStartDate(),
                    status,
                    request.warrantyUntil(),
                    notes);
        } catch (NumberFormatException exception) {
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

    private Asset owned(UUID companyId, UUID assetId) {
        return assets.findByIdAndCompanyId(assetId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Bem patrimonial"));
    }

    private void checkTag(UUID companyId, String assetTag, UUID excludeId) {
        if (assetTag != null && assets.existsTag(companyId, assetTag, excludeId)) {
            throw new AssetConflictException(AssetConflictException.Reason.DUPLICATE_TAG);
        }
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_VIEW)
                && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (!permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static BigDecimal money(String raw, boolean positive) {
        if (raw == null || !raw.matches("\\d+(?:\\.\\d{1,2})?")) throw invalid();
        BigDecimal value = new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY);
        if (value.precision() - value.scale() > 17 || positive && value.signum() <= 0) throw invalid();
        return value;
    }

    private static BigDecimal percent(String raw) {
        if (raw == null || !raw.matches("\\d+(?:\\.\\d{1,2})?")) throw invalid();
        return new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String text(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        return value.trim();
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Parâmetros patrimoniais inválidos.");
    }
}
