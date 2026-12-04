package com.finemp.assets;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssetDisposalRepository extends JpaRepository<AssetDisposal, UUID> {

    @Query("""
            select disposal from AssetDisposal disposal
             left join fetch disposal.buyer
             where disposal.company.id = :companyId
               and disposal.asset.id = :assetId
               and disposal.reversedAt is null
            """)
    Optional<AssetDisposal> findActive(
            @Param("companyId") UUID companyId,
            @Param("assetId") UUID assetId);

    @Query("""
            select disposal from AssetDisposal disposal
             left join fetch disposal.buyer
             where disposal.company.id = :companyId
               and disposal.asset.id in :assetIds
               and disposal.reversedAt is null
            """)
    List<AssetDisposal> findActive(
            @Param("companyId") UUID companyId,
            @Param("assetIds") Collection<UUID> assetIds);

    @Query("""
            select disposal from AssetDisposal disposal
             where disposal.company.id = :companyId
               and disposal.reversedAt is null
            """)
    List<AssetDisposal> findAllActive(@Param("companyId") UUID companyId);

    boolean existsByCompanyIdAndBuyerId(UUID companyId, UUID buyerId);
}
