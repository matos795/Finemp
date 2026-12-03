package com.finemp.accounting.sync.schedule;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingSyncScheduleRepository extends JpaRepository<AccountingSyncSchedule, UUID> {

    java.util.Optional<AccountingSyncSchedule> findByAccountingSourceId(UUID accountingSourceId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select schedule from AccountingSyncSchedule schedule where schedule.accountingSource.id = :sourceId")
    java.util.Optional<AccountingSyncSchedule> findLockedByAccountingSourceId(
            @Param("sourceId") UUID sourceId);

    @Query(value = """
            select *
              from accounting_sync_schedules
             where enabled = true
               and next_run_at <= :now
             order by next_run_at, id
             for update skip locked
             limit :limit
            """, nativeQuery = true)
    List<AccountingSyncSchedule> lockDue(
            @Param("now") Instant now,
            @Param("limit") int limit);
}
