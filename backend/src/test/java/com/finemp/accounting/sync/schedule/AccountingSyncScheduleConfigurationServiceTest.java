package com.finemp.accounting.sync.schedule;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.source.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.time.*;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountingSyncScheduleConfigurationServiceTest {

    private final AccountingSourceRepository sources = mock(AccountingSourceRepository.class);
    private final AccountingSyncScheduleRepository schedules = mock(AccountingSyncScheduleRepository.class);
    private final CompanyPermissionAuthorizationService permissions =
            mock(CompanyPermissionAuthorizationService.class);
    private final Clock clock = Clock.fixed(
            Instant.parse("2026-12-03T17:00:00Z"),
            ZoneOffset.UTC);
    private final AccountingSyncScheduleConfigurationService service =
            new AccountingSyncScheduleConfigurationService(sources, schedules, permissions, clock);

    @Test
    void createsDailyScheduleAndCalculatesNextOccurrenceInConfiguredZone() {
        UUID actor = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        AccountingSource source = source(sourceId, companyId, true, AccountingSourceType.QUESTOR);

        allow(actor, sourceId, companyId);
        when(sources.findLockedForSyncById(sourceId)).thenReturn(Optional.of(source));
        when(schedules.findLockedByAccountingSourceId(sourceId)).thenReturn(Optional.empty());
        when(schedules.findByAccountingSourceId(sourceId)).thenReturn(Optional.empty());
        when(schedules.saveAndFlush(any(AccountingSyncSchedule.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(true, "20:00", "America/Sao_Paulo", null));

        assertThat(result.configured()).isTrue();
        assertThat(result.enabled()).isTrue();
        assertThat(result.localTime()).isEqualTo("20:00");
        assertThat(result.zoneId()).isEqualTo("America/Sao_Paulo");
        assertThat(result.windowStrategy()).isEqualTo("CURRENT_MONTH_TO_TODAY");
        assertThat(result.nextRunAt()).isEqualTo(Instant.parse("2026-12-03T23:00:00Z"));
    }

    @Test
    void afterTodaysLocalTimeSchedulesTomorrow() {
        assertThat(AccountingSyncScheduleConfigurationService.nextOccurrence(
                LocalTime.of(10, 0),
                ZoneId.of("America/Sao_Paulo"),
                Instant.parse("2026-12-03T17:00:00Z")))
                .isEqualTo(Instant.parse("2026-12-04T13:00:00Z"));
    }

    @Test
    void invalidZoneAndInactiveSourceFailWithoutCreatingSchedule() {
        UUID actor = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        AccountingSource source = source(sourceId, companyId, false, AccountingSourceType.QUESTOR);

        allow(actor, sourceId, companyId);
        when(sources.findLockedForSyncById(sourceId)).thenReturn(Optional.of(source));

        assertThatThrownBy(() -> service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(true, "20:00", "America/Sao_Paulo", null)))
                .isInstanceOf(IllegalArgumentException.class);

        verify(schedules).findLockedByAccountingSourceId(sourceId);
        verify(schedules, never()).saveAndFlush(any(AccountingSyncSchedule.class));
        verify(schedules, never()).flush();
    }

    @Test
    void concurrentFirstCreationIsReportedAsStaleInsteadOfIntegrityFailure() {
        UUID actor = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        AccountingSource source = source(sourceId, companyId, true, AccountingSourceType.QUESTOR);
        AccountingSyncSchedule concurrent = mock(AccountingSyncSchedule.class);

        allow(actor, sourceId, companyId);
        when(schedules.findLockedByAccountingSourceId(sourceId)).thenReturn(Optional.empty());
        when(sources.findLockedForSyncById(sourceId)).thenReturn(Optional.of(source));
        when(schedules.findByAccountingSourceId(sourceId)).thenReturn(Optional.of(concurrent));

        assertThatThrownBy(() -> service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(true, "20:00", "America/Sao_Paulo", null)))
                .isInstanceOf(AccountingSyncScheduleConflictException.class);

        verify(schedules, never()).saveAndFlush(any(AccountingSyncSchedule.class));
    }

    @Test
    void staleVersionIsRejectedAndFreshPermissionIsRequired() {
        UUID actor = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        AccountingSource source = source(sourceId, companyId, true, AccountingSourceType.QUESTOR);
        AccountingSyncSchedule existing = mock(AccountingSyncSchedule.class);

        allow(actor, sourceId, companyId);
        when(sources.findLockedForSyncById(sourceId)).thenReturn(Optional.of(source));
        when(schedules.findLockedByAccountingSourceId(sourceId)).thenReturn(Optional.of(existing));
        when(existing.getVersion()).thenReturn(5L);

        assertThatThrownBy(() -> service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(true, "20:00", "America/Sao_Paulo", 4L)))
                .isInstanceOf(AccountingSyncScheduleConflictException.class);

        reset(sources, schedules, permissions);
        when(sources.findCompanyIdById(sourceId)).thenReturn(Optional.of(companyId));
        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.QUESTOR_SYNC))
                .thenReturn(false);

        assertThatThrownBy(() -> service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(true, "20:00", "America/Sao_Paulo", null)))
                .isInstanceOf(OrganizationAccessDeniedException.class);

        verify(sources, never()).findLockedForSyncById(sourceId);
    }

    @Test
    void fileImportSourceCannotReceiveSchedule() {
        UUID actor = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        AccountingSource source = source(sourceId, companyId, true, AccountingSourceType.FILE_IMPORT);

        allow(actor, sourceId, companyId);
        when(sources.findLockedForSyncById(sourceId)).thenReturn(Optional.of(source));

        assertThatThrownBy(() -> service.save(actor, sourceId,
                new AccountingSyncScheduleRequest(false, "20:00", "America/Sao_Paulo", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void allow(UUID actor, UUID sourceId, UUID companyId) {
        when(sources.findCompanyIdById(sourceId)).thenReturn(Optional.of(companyId));
        when(permissions.hasFreshPermission(actor, companyId, CompanyPermission.QUESTOR_SYNC))
                .thenReturn(true);
    }

    private AccountingSource source(
            UUID sourceId,
            UUID companyId,
            boolean active,
            AccountingSourceType type) {
        AccountingSource source = mock(AccountingSource.class);
        when(source.getId()).thenReturn(sourceId);
        when(source.isActive()).thenReturn(active);
        when(source.getType()).thenReturn(type);
        return source;
    }
}
