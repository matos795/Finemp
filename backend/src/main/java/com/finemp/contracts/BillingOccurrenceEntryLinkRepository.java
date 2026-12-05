package com.finemp.contracts;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillingOccurrenceEntryLinkRepository
        extends JpaRepository<BillingOccurrenceEntryLink, UUID> {

    @Query("""
            select link from BillingOccurrenceEntryLink link
             where link.company.id=:companyId
               and link.occurrence.id=:occurrenceId
            """)
    Optional<BillingOccurrenceEntryLink> findByOccurrence(
            @Param("companyId") UUID companyId,
            @Param("occurrenceId") UUID occurrenceId);

    @Query("""
            select link from BillingOccurrenceEntryLink link
             where link.company.id=:companyId
               and link.occurrence.id in :occurrenceIds
            """)
    List<BillingOccurrenceEntryLink> findByOccurrences(
            @Param("companyId") UUID companyId,
            @Param("occurrenceIds") Collection<UUID> occurrenceIds);
}
