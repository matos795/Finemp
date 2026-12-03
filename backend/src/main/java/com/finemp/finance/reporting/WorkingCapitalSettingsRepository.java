package com.finemp.finance.reporting;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkingCapitalSettingsRepository extends JpaRepository<WorkingCapitalSettings, UUID> {
}
