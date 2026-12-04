package com.finemp.debt;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DebtInstallmentEntryLinkRepository extends JpaRepository<DebtInstallmentEntryLink, UUID> {

    @Query("""
            select count(link) > 0 from DebtInstallmentEntryLink link
             where link.company.id = :companyId
               and link.installment.agreement.id = :debtId
            """)
    boolean existsForAgreement(@Param("companyId") UUID companyId, @Param("debtId") UUID debtId);
}
