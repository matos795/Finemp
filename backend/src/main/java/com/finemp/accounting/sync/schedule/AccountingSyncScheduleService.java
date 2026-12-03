package com.finemp.accounting.sync.schedule;

import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.accounting.sync.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountingSyncScheduleService {

    private final AccountingSyncScheduleRepository schedules;
    private final SyncRunRepository runs;
    private final SyncRunEventRepository events;
    private final AccountingSourceRepository sources;

    public AccountingSyncScheduleService(
            AccountingSyncScheduleRepository schedules,
            SyncRunRepository runs,
            SyncRunEventRepository events,
            AccountingSourceRepository sources) {
        this.schedules = schedules;
        this.runs = runs;
        this.events = events;
        this.sources = sources;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int enqueueDue(Instant now, int limit) {
        if (now == null || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Invalid sync schedule poll.");
        }

        int enqueued = 0;
        for (AccountingSyncSchedule schedule : schedules.lockDue(now, limit)) {
            Instant dueAt = schedule.getNextRunAt();
            schedule.advanceAfter(dueAt, now);

            var source = sources.findLockedForSyncById(schedule.getAccountingSource().getId())
                    .orElse(null);
            if (source == null
                    || !schedule.isEnabled()
                    || !source.isActive()
                    || source.getType() != AccountingSourceType.QUESTOR) {
                continue;
            }

            if (runs.existsByAccountingSourceIdAndStatusIn(
                    source.getId(),
                    Set.of(SyncRunStatus.REQUESTED, SyncRunStatus.RUNNING))) {
                continue;
            }

            LocalDate localDate = now.atZone(schedule.getZoneId()).toLocalDate();
            LocalDate start = switch (schedule.getWindowStrategy()) {
                case CURRENT_MONTH_TO_TODAY -> localDate.withDayOfMonth(1);
            };
            LocalDate end = localDate;

            UUID key = occurrenceKey(schedule.getId(), dueAt);
            SyncRun run = runs.save(
                    SyncRun.scheduled(
                            source,
                            key,
                            SyncRunMode.INITIAL,
                            start,
                            end,
                            now));

            events.save(new SyncRunEvent(run, SyncRunActorType.SYSTEM, null, now));
            schedule.markEnqueued(now);
            enqueued++;
        }
        return enqueued;
    }

    static UUID occurrenceKey(UUID scheduleId, Instant dueAt) {
        return UUID.nameUUIDFromBytes(
                (scheduleId + "|" + dueAt).getBytes(StandardCharsets.UTF_8));
    }
}
