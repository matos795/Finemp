package com.finemp.success;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClientSuccessActionRepository
        extends JpaRepository<ClientSuccessAction, UUID> {

    @Query("""
            select action
            from ClientSuccessAction action
            where action.company.id = :companyId
              and (:status is null or action.status = :status)
              and (:responsible = '' or lower(action.responsible) like lower(concat('%', :responsible, '%')))
            """)
    Page<ClientSuccessAction> search(
            @Param("companyId") UUID companyId,
            @Param("status") ClientSuccessActionStatus status,
            @Param("responsible") String responsible,
            Pageable pageable);

    @Query("""
            select new com.finemp.success.ClientSuccessResponsibleSummary(
                action.responsible,
                sum(case when action.status = :openStatus then 1 else 0 end),
                sum(case when action.status = :inProgressStatus then 1 else 0 end),
                sum(case when action.status = :doneStatus then 1 else 0 end),
                sum(case when action.status = :canceledStatus then 1 else 0 end),
                count(action)
            )
            from ClientSuccessAction action
            where action.company.id = :companyId
            group by action.responsible
            order by lower(action.responsible)
            """)
    java.util.List<ClientSuccessResponsibleSummary> summarizeByResponsible(
            @Param("companyId") UUID companyId,
            @Param("openStatus") ClientSuccessActionStatus openStatus,
            @Param("inProgressStatus") ClientSuccessActionStatus inProgressStatus,
            @Param("doneStatus") ClientSuccessActionStatus doneStatus,
            @Param("canceledStatus") ClientSuccessActionStatus canceledStatus);

    boolean existsByDecisionIdAndCompanyId(UUID decisionId, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select action
            from ClientSuccessAction action
            where action.id = :id
              and action.company.id = :companyId
            """)
    Optional<ClientSuccessAction> findLockedByIdAndCompanyId(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId);
}
