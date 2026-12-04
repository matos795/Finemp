package com.finemp.inventory;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface InventoryAdjustmentRepository extends JpaRepository<InventoryAdjustment, UUID> {

    Optional<InventoryAdjustment> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select adjustment from InventoryAdjustment adjustment
             where adjustment.id = :id
               and adjustment.company.id = :companyId
            """)
    Optional<InventoryAdjustment> findLockedByIdAndCompanyId(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId);

    @Query("""
            select adjustment from InventoryAdjustment adjustment
             where adjustment.company.id = :companyId
               and adjustment.product.id = :productId
             order by adjustment.adjustmentDate asc, adjustment.movementSequence asc
            """)
    List<InventoryAdjustment> findHistory(
            @Param("companyId") UUID companyId,
            @Param("productId") UUID productId);

    @Query("""
            select adjustment from InventoryAdjustment adjustment
             where adjustment.company.id = :companyId
               and (:productId is null or adjustment.product.id = :productId)
               and (cast(:fromDate as date) is null or adjustment.adjustmentDate >= :fromDate)
               and (cast(:toDate as date) is null or adjustment.adjustmentDate <= :toDate)
            """)
    Page<InventoryAdjustment> search(
            @Param("companyId") UUID companyId,
            @Param("productId") UUID productId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);

    /** Histórico completo da Company (ou de um produto) para o Kardex; o filtro de período é aplicado depois. */
    @Query("""
            select adjustment from InventoryAdjustment adjustment
              join fetch adjustment.product product
             where adjustment.company.id = :companyId
               and (:productId is null or product.id = :productId)
             order by product.id asc, adjustment.adjustmentDate asc, adjustment.movementSequence asc
            """)
    List<InventoryAdjustment> findKardexHistory(
            @Param("companyId") UUID companyId,
            @Param("productId") UUID productId);
}
