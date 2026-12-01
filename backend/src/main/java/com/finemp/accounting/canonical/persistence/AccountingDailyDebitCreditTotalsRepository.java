package com.finemp.accounting.canonical.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingDailyDebitCreditTotalsRepository
        extends JpaRepository<AccountingDailyDebitCreditTotals, UUID> {

    Optional<AccountingDailyDebitCreditTotals>
            findByAccountingSourceIdAndEstablishmentCodeAndSourceAccountIdAndDayAndEntryTypeCodeAndSupersededAtIsNull(
                    UUID accountingSourceId,
                    String establishmentCode,
                    String sourceAccountId,
                    LocalDate day,
                    String entryTypeCode);

    List<AccountingDailyDebitCreditTotals>
            findAllByAccountingSourceIdAndDayBetweenAndSupersededAtIsNull(
                    UUID accountingSourceId,
                    LocalDate startDate,
                    LocalDate endDate);
}
