package com.finemp.contracts;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractAdjustmentRepository extends JpaRepository<ContractAdjustment, UUID> {

    @Query("""
            select a from ContractAdjustment a
            where a.companyId = :companyId and a.contractId = :contractId
            order by a.adjustmentDate, a.appliedAt
            """)
    List<ContractAdjustment> history(
            @Param("companyId") UUID companyId,
            @Param("contractId") UUID contractId);

    @Query("""
            select a from ContractAdjustment a
            where a.companyId = :companyId and a.contractId in :contractIds
            order by a.contractId, a.adjustmentDate, a.appliedAt
            """)
    List<ContractAdjustment> histories(
            @Param("companyId") UUID companyId,
            @Param("contractIds") Collection<UUID> contractIds);

    boolean existsByCompanyIdAndContractId(UUID companyId, UUID contractId);
}
