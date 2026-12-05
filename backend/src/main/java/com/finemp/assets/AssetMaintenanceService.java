package com.finemp.assets;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.administration.SaasResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AssetMaintenanceService {

    private final AssetRepository assets;
    private final AssetMaintenanceRepository maintenances;
    private final CompanyPermissionAuthorizationService permissions;
    private final Clock clock;

    public AssetMaintenanceService(
            AssetRepository assets,
            AssetMaintenanceRepository maintenances,
            CompanyPermissionAuthorizationService permissions,
            Clock clock) {
        this.assets = assets;
        this.maintenances = maintenances;
        this.permissions = permissions;
        this.clock = clock;
    }

    public PagedResponse<AssetMaintenanceResponse> list(
            UUID actor,
            UUID companyId,
            UUID assetId,
            int page,
            int size) {
        requireRead(actor, companyId);
        if (page < 0 || size < 1 || size > 100) throw invalid();
        ownedAsset(companyId, assetId);

        var result = maintenances.findByCompanyIdAndAssetId(
                companyId,
                assetId,
                PageRequest.of(
                        page,
                        size,
                        Sort.by("maintenanceDate").descending()
                                .and(Sort.by("id").descending())));

        return PagedResponse.from(result, AssetMaintenanceResponse::from);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetMaintenanceResponse create(
            UUID actor,
            UUID companyId,
            UUID assetId,
            AssetMaintenanceRequest request) {
        requireManage(actor, companyId);
        Asset asset = lockedAsset(companyId, assetId);
        Values values = values(asset, request, false, null);

        if (Boolean.TRUE.equals(request.markAssetInMaintenance())) {
            if (asset.getStatus() == AssetStatus.DISPOSED
                    || request.expectedAssetVersion() == null
                    || request.expectedAssetVersion() < 0
                    || asset.getVersion() != request.expectedAssetVersion()) {
                throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
            }
            asset.markInMaintenance();
        }

        Instant now = Instant.now(clock);
        var saved = maintenances.saveAndFlush(new AssetMaintenance(
                asset,
                values.maintenanceDate(),
                values.description(),
                values.amount(),
                values.odometerKm(),
                actor,
                now));
        return AssetMaintenanceResponse.from(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetMaintenanceResponse update(
            UUID actor,
            UUID companyId,
            UUID assetId,
            UUID maintenanceId,
            AssetMaintenanceRequest request) {
        requireManage(actor, companyId);
        Asset asset = lockedAsset(companyId, assetId);
        AssetMaintenance maintenance = maintenances
                .findByIdAndCompanyIdAndAssetId(maintenanceId, companyId, assetId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Manutenção patrimonial"));
        Values values = values(asset, request, true, maintenance.getOdometerKm());

        if (maintenance.getVersion() != request.expectedVersion()) {
            throw new AssetConflictException(AssetConflictException.Reason.STALE_VERSION);
        }

        maintenance.replace(
                values.maintenanceDate(),
                values.description(),
                values.amount(),
                values.odometerKm(),
                actor,
                Instant.now(clock));
        maintenances.flush();
        return AssetMaintenanceResponse.from(maintenance);
    }

    private Values values(
            Asset asset,
            AssetMaintenanceRequest request,
            boolean update,
            Integer existingOdometerKm) {
        if (request == null
                || request.maintenanceDate() == null
                || update && (request.expectedVersion() == null || request.expectedVersion() < 0)
                || !update && request.expectedVersion() != null) {
            throw invalid();
        }

        String description = request.description() == null ? "" : request.description().trim();
        if (description.length() < 3 || description.length() > 250
                || request.maintenanceDate().isBefore(asset.getAcquisitionDate())) {
            throw invalid();
        }

        BigDecimal amount = optionalMoney(request.amount());
        Integer odometerKm = request.odometerKm();
        if (odometerKm != null && odometerKm < 0) {
            throw invalid();
        }
        if (odometerKm != null
                && asset.getCategory() != AssetCategory.VEHICLE
                && (!update || !java.util.Objects.equals(existingOdometerKm, odometerKm))) {
            throw invalid();
        }

        if (update && Boolean.TRUE.equals(request.markAssetInMaintenance())) {
            throw invalid();
        }

        return new Values(request.maintenanceDate(), description, amount, odometerKm);
    }

    private Asset lockedAsset(UUID companyId, UUID assetId) {
        if (companyId == null || assetId == null) {
            throw new SaasResourceNotFoundException("Bem patrimonial");
        }
        return assets.findLockedByIdAndCompanyId(assetId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Bem patrimonial"));
    }

    private Asset ownedAsset(UUID companyId, UUID assetId) {
        if (companyId == null || assetId == null) {
            throw new SaasResourceNotFoundException("Bem patrimonial");
        }
        return assets.findByIdAndCompanyId(assetId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Bem patrimonial"));
    }

    private static BigDecimal optionalMoney(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim();
        if (!value.matches("\\d+(?:\\.\\d{1,2})?")) throw invalid();
        BigDecimal result = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
        if (result.precision() - result.scale() > 17) throw invalid();
        return result;
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_VIEW)
                    && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Manutenção patrimonial inválida.");
    }

    private record Values(
            java.time.LocalDate maintenanceDate,
            String description,
            BigDecimal amount,
            Integer odometerKm) {
    }
}
