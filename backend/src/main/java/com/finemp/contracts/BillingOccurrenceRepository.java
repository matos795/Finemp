package com.finemp.contracts;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillingOccurrenceRepository extends JpaRepository<BillingOccurrence, UUID> {

    boolean existsByCompanyIdAndContractId(UUID companyId, UUID contractId);

    @EntityGraph(attributePaths = {"contract", "contract.businessPartner"})
    List<BillingOccurrence> findByCompanyIdAndCompetence(UUID companyId, LocalDate competence);

    @EntityGraph(attributePaths = {"contract", "contract.businessPartner"})
    @Query("""
            select occurrence from BillingOccurrence occurrence
             where occurrence.id=:occurrenceId
               and occurrence.companyId=:companyId
            """)
    java.util.Optional<BillingOccurrence> findDetailedByIdAndCompanyId(
            @Param("occurrenceId") UUID occurrenceId,
            @Param("companyId") UUID companyId);

    interface GeneratedKey {
        UUID getContractId();
        LocalDate getCompetence();
    }

    @Query("""
            select occurrence.contract.id as contractId, occurrence.competence as competence
              from BillingOccurrence occurrence
             where occurrence.companyId = :companyId
               and occurrence.competence <= :through
            """)
    List<GeneratedKey> generatedThrough(
            @Param("companyId") UUID companyId,
            @Param("through") LocalDate through);

    /** Idempotente por contrato + competência: uma geração concorrente não duplica a ocorrência. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            INSERT INTO billing_occurrences (
                id, company_id, contract_id, competence, due_date, amount, direction, description,
                billing_period_months, contract_version, status, generated_by, created_at)
            VALUES (
                :id, :companyId, :contractId, :competence, :dueDate, :amount, :direction, :description,
                :period, :contractVersion, 'GENERATED', :generatedBy, :createdAt)
            ON CONFLICT (company_id, contract_id, competence) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("companyId") UUID companyId,
            @Param("contractId") UUID contractId,
            @Param("competence") LocalDate competence,
            @Param("dueDate") LocalDate dueDate,
            @Param("amount") BigDecimal amount,
            @Param("direction") String direction,
            @Param("description") String description,
            @Param("period") int period,
            @Param("contractVersion") long contractVersion,
            @Param("generatedBy") UUID generatedBy,
            @Param("createdAt") Instant createdAt);
}
