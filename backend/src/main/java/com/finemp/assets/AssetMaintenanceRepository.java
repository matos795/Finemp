package com.finemp.assets;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetMaintenanceRepository extends JpaRepository<AssetMaintenance, UUID> {

    Page<AssetMaintenance> findByCompanyIdAndAssetId(
            UUID companyId,
            UUID assetId,
            Pageable pageable);

    Optional<AssetMaintenance> findByIdAndCompanyIdAndAssetId(
            UUID id,
            UUID companyId,
            UUID assetId);

    boolean existsByCompanyIdAndAssetIdAndMaintenanceDateBefore(
            UUID companyId,
            UUID assetId,
            java.time.LocalDate acquisitionDate);
}
