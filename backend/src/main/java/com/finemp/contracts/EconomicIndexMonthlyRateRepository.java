package com.finemp.contracts;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EconomicIndexMonthlyRateRepository extends JpaRepository<EconomicIndexMonthlyRate, UUID> {

    List<EconomicIndexMonthlyRate> findByTypeAndReferenceMonthIn(
            EconomicIndexType type,
            Collection<LocalDate> referenceMonths);

    List<EconomicIndexMonthlyRate> findByTypeAndReferenceMonthBetweenOrderByReferenceMonth(
            EconomicIndexType type,
            LocalDate startInclusive,
            LocalDate endInclusive);
}
