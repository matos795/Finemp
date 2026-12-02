package com.finemp.contracts;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface ContractRepository extends JpaRepository<Contract, UUID> {

    Optional<Contract> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndBusinessPartnerId(UUID companyId, UUID businessPartnerId);

    @EntityGraph(attributePaths = "businessPartner")
    @Query("""
            select contract
              from Contract contract
              join contract.businessPartner partner
             where contract.company.id = :companyId
               and (:active is null or contract.values.active = :active)
               and (
                    :search = ''
                    or lower(contract.values.description) like lower(concat('%', :search, '%'))
                    or lower(partner.profile.name) like lower(concat('%', :search, '%'))
                    or lower(partner.profile.tradeName) like lower(concat('%', :search, '%'))
               )
            """)
    Page<Contract> search(
            @Param("companyId") UUID companyId,
            @Param("search") String search,
            @Param("active") Boolean active,
            Pageable pageable);

    /** Contratos ativos já iniciados até a competência alvo (a agenda decide o ciclo e o término). */
    @EntityGraph(attributePaths = "businessPartner")
    @Query("""
            select contract
              from Contract contract
             where contract.company.id = :companyId
               and contract.values.active = true
               and contract.values.startDate <= :through
            """)
    List<Contract> activeStartedBy(
            @Param("companyId") UUID companyId,
            @Param("through") LocalDate through);
}
