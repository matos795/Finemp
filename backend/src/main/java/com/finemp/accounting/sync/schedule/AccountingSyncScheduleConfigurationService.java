package com.finemp.accounting.sync.schedule;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.source.AccountingSource;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.time.*;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AccountingSyncScheduleConfigurationService {

    private final AccountingSourceRepository sources;
    private final AccountingSyncScheduleRepository schedules;
    private final CompanyPermissionAuthorizationService permissions;
    private final Clock clock;

    public AccountingSyncScheduleConfigurationService(
            AccountingSourceRepository sources,
            AccountingSyncScheduleRepository schedules,
            CompanyPermissionAuthorizationService permissions,
            Clock clock) {
        this.sources = sources;
        this.schedules = schedules;
        this.permissions = permissions;
        this.clock = clock;
    }

    public AccountingSyncScheduleResponse get(UUID actorId, UUID sourceId) {
        AccountingSource source = requireReadableSource(actorId, sourceId);
        requireQuestor(source);

        return schedules.findByAccountingSourceId(sourceId)
                .map(AccountingSyncScheduleResponse::from)
                .orElseGet(() -> AccountingSyncScheduleResponse.absent(sourceId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AccountingSyncScheduleResponse save(
            UUID actorId,
            UUID sourceId,
            AccountingSyncScheduleRequest request) {

        if (request == null) throw invalid();

        requireAccess(actorId, sourceId);
        var existing = schedules.findLockedByAccountingSourceId(sourceId);
        AccountingSource source = sources.findLockedForSyncById(sourceId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireAccess(actorId, sourceId);
        requireQuestor(source);

        boolean enabled = Boolean.TRUE.equals(request.enabled());
        if (enabled && !source.isActive()) {
            throw new IllegalArgumentException("Inactive accounting source cannot schedule sync.");
        }

        LocalTime localTime = parseTime(request.localTime());
        ZoneId zone = parseZone(request.zoneId());
        Instant now = clock.instant();
        Instant nextRunAt = nextOccurrence(localTime, zone, now);

        if (existing.isEmpty()) {
            var createdConcurrently = schedules.findByAccountingSourceId(sourceId);
            if (createdConcurrently.isPresent() || request.expectedVersion() != null) {
                throw new AccountingSyncScheduleConflictException(
                        AccountingSyncScheduleConflictException.Reason.STALE_VERSION);
            }
            var created = schedules.saveAndFlush(new AccountingSyncSchedule(
                    source,
                    enabled,
                    localTime,
                    zone,
                    AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY,
                    nextRunAt));
            return AccountingSyncScheduleResponse.from(created);
        }

        AccountingSyncSchedule schedule = existing.get();
        if (request.expectedVersion() == null
                || request.expectedVersion() < 0
                || schedule.getVersion() != request.expectedVersion()) {
            throw new AccountingSyncScheduleConflictException(
                    AccountingSyncScheduleConflictException.Reason.STALE_VERSION);
        }

        schedule.reconfigure(enabled, localTime, zone, nextRunAt);
        schedules.flush();
        return AccountingSyncScheduleResponse.from(schedule);
    }

    static Instant nextOccurrence(LocalTime localTime, ZoneId zone, Instant now) {
        ZonedDateTime localNow = now.atZone(zone);
        ZonedDateTime candidate = ZonedDateTime.of(localNow.toLocalDate(), localTime, zone);
        if (!candidate.toInstant().isAfter(now)) {
            candidate = ZonedDateTime.of(localNow.toLocalDate().plusDays(1), localTime, zone);
        }
        return candidate.toInstant();
    }

    private AccountingSource requireReadableSource(UUID actorId, UUID sourceId) {
        requireAccess(actorId, sourceId);
        return sources.findForReadingById(sourceId)
                .orElseThrow(OrganizationAccessDeniedException::new);
    }

    private void requireAccess(UUID actorId, UUID sourceId) {
        UUID companyId = sources.findCompanyIdById(sourceId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.QUESTOR_SYNC)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void requireQuestor(AccountingSource source) {
        if (source.getType() != AccountingSourceType.QUESTOR) {
            throw new IllegalArgumentException("Only Questor sources support scheduled synchronization.");
        }
    }

    private static LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeException exception) {
            throw invalid();
        }
    }

    private static ZoneId parseZone(String value) {
        try {
            return ZoneId.of(value);
        } catch (DateTimeException exception) {
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid accounting sync schedule.");
    }
}
