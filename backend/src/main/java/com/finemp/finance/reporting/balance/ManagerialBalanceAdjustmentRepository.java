package com.finemp.finance.reporting.balance;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManagerialBalanceAdjustmentRepository
        extends JpaRepository<ManagerialBalanceAdjustment, UUID> {

    Optional<ManagerialBalanceAdjustment> findByIdAndCompanyId(UUID id, UUID companyId);

    List<ManagerialBalanceAdjustment>
            findAllByCompanyIdOrderByValidFromDescDescriptionAscIdAsc(UUID companyId);

    List<ManagerialBalanceAdjustment>
            findAllByCompanyIdAndActiveOrderByValidFromDescDescriptionAscIdAsc(
                    UUID companyId,
                    boolean active);
}
