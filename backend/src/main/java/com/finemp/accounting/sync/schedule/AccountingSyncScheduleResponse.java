package com.finemp.accounting.sync.schedule;

import java.time.Instant;
import java.util.UUID;

public record AccountingSyncScheduleResponse(
        UUID accountingSourceId,
        boolean configured,
        boolean enabled,
        String localTime,
        String zoneId,
        String windowStrategy,
        Instant nextRunAt,
        Instant lastEnqueuedAt,
        Long version) {

    static AccountingSyncScheduleResponse absent(UUID sourceId) {
        return new AccountingSyncScheduleResponse(
                sourceId,
                false,
                false,
                null,
                null,
                AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY.name(),
                null,
                null,
                null);
    }

    static AccountingSyncScheduleResponse from(AccountingSyncSchedule schedule) {
        return new AccountingSyncScheduleResponse(
                schedule.getAccountingSource().getId(),
                true,
                schedule.isEnabled(),
                schedule.getLocalTime().toString(),
                schedule.getZoneId().getId(),
                schedule.getWindowStrategy().name(),
                schedule.getNextRunAt(),
                schedule.getLastEnqueuedAt(),
                schedule.getVersion());
    }
}
