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
import java.time.YearMonth;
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
    private final CompanyRepository companies;
    private final BusinessPartnerRepository partners;
    private final ResultCenterRepository centers;
    private final CompanyPermissionAuthorizationService permissions;
    private final Clock clock;

    public AssetService(
            AssetRepository assets,
            AssetDisposalRepository disposals,
            CompanyRepository companies,
            BusinessPartnerRepository partners,
            ResultCenterRepository centers,
            CompanyPermissionAuthorizationService permissions,
            Clock clock) {
        this.assets = assets;
        this.disposals = disposals;
        this.companies = companies;
        this.partners = partners;
        this.centers = centers;
        this.permissions = permissions;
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
     * Posição patrimonial em {@code asOf} (padrão: hoje). Segue {@code bemAtivoEm} da
     * referência: participa quem foi adquirido até a data e não tem baixa vigente com
     * data menor ou igual a ela. O status atual não apaga o passado.
     */
    public AssetSummaryResponse summary(UUID actor, UUID companyId, LocalDate requestedAsOf) {
        requireRead(actor, companyId);
        LocalDate asOf = requestedAsOf == null ? LocalDate.now(clock) : requestedAsOf;

        Map<UUID, LocalDate> disposalDates = new HashMap<>();
        for (var disposal : disposals.findAllActive(companyId)) {
            disposalDates.put(disposal.getAsset().getId(), disposal.getDisposalDate());
        }

        long count = 0;
        BigDecimal acquisition = BigDecimal.ZERO;
        BigDecimal book = BigDecimal.ZERO;
        BigDecimal monthly = BigDecimal.ZERO;

        try (var stream = assets.streamByCompany(companyId)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                Asset asset = iterator.next();
                LocalDate disposalDate = disposalDates.get(asset.getId());
                if (asset.getAcquisitionDate().isAfter(asOf)
                        // Sem fato datado de baixa não há como situar o bem no tempo: fora.
                        || asset.getStatus() == AssetStatus.DISPOSED && disposalDate == null
                        || disposalDate != null && !disposalDate.isAfter(asOf)) {
                    continue;
                }
                count += 1;
                acquisition = acquisition.add(asset.getAcquisitionValue());
                var input = asset.depreciationInput(disposalDate);
                book = book.add(AssetDepreciationCalculator.bookValue(input, asOf));
                monthly = monthly.add(
                        AssetDepreciationCalculator.depreciationForMonth(
                                input,
                                YearMonth.from(asOf)));
            }
        }

        return new AssetSummaryResponse(
                count,
                money(acquisition),
                money(book),
                money(monthly));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetResponse create(UUID actor, UUID companyId, AssetRequest request) {
        Company company = writeOwner(actor, companyId);
        if (request == null || request.expectedVersion() != null) throw invalid();

        AssetValues values = values(companyId, request);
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

        Asset asset = owned(companyId, assetId);
        if (asset.getVersion() != request.expectedVersion()) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }
        if (asset.getStatus() == AssetStatus.DISPOSED) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }

        AssetValues values = values(companyId, request);
        checkTag(companyId, values.assetTag(), assetId);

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

            if (quantity < 1
                    || life < 0
                    || depreciable && life < 1
                    || residual.signum() < 0
                    || residual.compareTo(new BigDecimal("90")) > 0
                    || request.description() == null
                    || request.description().trim().length() < 2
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
                    text(request.assetTag()),
                    request.description().trim(),
                    category,
                    text(request.brandModel()),
                    text(request.serialNumber()),
                    request.acquisitionDate(),
                    acquisitionValue,
                    quantity,
                    partner,
                    text(request.documentReference()),
                    center,
                    text(request.location()),
                    text(request.responsible()),
                    life,
                    residual,
                    depreciable,
                    request.depreciationStartDate(),
                    status,
                    request.warrantyUntil(),
                    text(request.notes()));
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
        if (positive && value.signum() <= 0) throw invalid();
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
