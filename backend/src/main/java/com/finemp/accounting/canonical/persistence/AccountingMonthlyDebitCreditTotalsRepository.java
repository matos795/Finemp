package com.finemp.accounting.canonical.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingMonthlyDebitCreditTotalsRepository
        extends JpaRepository<AccountingMonthlyDebitCreditTotals, UUID> {

    Optional<AccountingMonthlyDebitCreditTotals>
            findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndMonthAndEntryTypeCodeAndSupersededAtIsNull(
                    UUID accountingSourceId,
                    String establishmentCode,
                    String sourceAccountId,
                    LocalDate month,
                    String entryTypeCode);

    List<AccountingMonthlyDebitCreditTotals>
            findAllByAccountingSourceIdAndMonthBetweenAndSupersededAtIsNull(
                    UUID accountingSourceId,
                    LocalDate startDate,
                    LocalDate endDate);
}
