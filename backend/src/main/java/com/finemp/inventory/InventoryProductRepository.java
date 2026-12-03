package com.finemp.inventory;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface InventoryProductRepository extends JpaRepository<InventoryProduct, UUID> {

    Optional<InventoryProduct> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select product from InventoryProduct product
             where product.id = :id
               and product.company.id = :companyId
            """)
    Optional<InventoryProduct> findLockedByIdAndCompanyId(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId);

    @Query("""
            select product from InventoryProduct product
             where product.company.id = :companyId
               and (:search = ''
                    or lower(product.description) like lower(concat('%', :search, '%'))
                    or lower(coalesce(product.sku, '')) like lower(concat('%', :search, '%'))
                    or lower(coalesce(product.ean, '')) like lower(concat('%', :search, '%')))
               and (:active is null or product.active = :active)
            """)
    Page<InventoryProduct> search(
            @Param("companyId") UUID companyId,
            @Param("search") String search,
            @Param("active") Boolean active,
            Pageable pageable);

    @Query("""
            select count(product) > 0 from InventoryProduct product
             where product.company.id = :companyId
               and product.sku is not null
               and lower(trim(product.sku)) = lower(trim(:sku))
               and (:excludeId is null or product.id <> :excludeId)
            """)
    boolean existsSku(
            @Param("companyId") UUID companyId,
            @Param("sku") String sku,
            @Param("excludeId") UUID excludeId);
}
