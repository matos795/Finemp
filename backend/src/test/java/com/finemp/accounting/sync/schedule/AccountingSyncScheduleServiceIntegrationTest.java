package com.finemp.accounting.sync.schedule;

import static org.assertj.core.api.Assertions.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.accounting.source.*;
import com.finemp.accounting.sync.*;
import com.finemp.company.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class AccountingSyncScheduleServiceIntegrationTest {

    @Autowired private AccountingSyncScheduleRepository schedules;
    @Autowired private AccountingSyncScheduleService service;
    @Autowired private AccountingSourceRepository sources;
    @Autowired private CompanyRepository companies;
    @Autowired private SyncRunRepository runs;
    @Autowired private SyncRunEventRepository events;

    @Test
    void enqueuesSystemRunForCurrentMonthAndAdvancesOccurrence() {
        Instant now = Instant.parse("2026-12-03T23:00:00Z");
        var source = source("30303030000130", true, AccountingSourceType.QUESTOR);
        var schedule = schedules.saveAndFlush(new AccountingSyncSchedule(
                source,
                true,
                LocalTime.of(20, 0),
                ZoneId.of("America/Sao_Paulo"),
                AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY,
                Instant.parse("2026-12-03T23:00:00Z")));

        int created = service.enqueueDue(now, 25);

        assertThat(created).isEqualTo(1);
        var run = runs.findFirstByAccountingSourceIdOrderByRequestedAtDescIdDesc(source.getId()).orElseThrow();
        assertThat(run.getRequestedByUserId()).isNull();
        assertThat(run.getRequestActorType()).isEqualTo(SyncRunActorType.SYSTEM);
        assertThat(run.getMode()).isEqualTo(SyncRunMode.INITIAL);
        assertThat(run.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(run.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(run.getStatus()).isEqualTo(SyncRunStatus.REQUESTED);

        var eventPage = events.findAllBySyncRunIdAndSyncRunAccountingSourceId(
                run.getId(),
                source.getId(),
                PageRequest.of(0, 10, Sort.by("transitionIndex")));
        assertThat(eventPage.getContent()).singleElement()
                .satisfies(event -> {
                    assertThat(event.getActorType()).isEqualTo(SyncRunActorType.SYSTEM);
                    assertThat(event.getActorId()).isNull();
                });

        assertThat(schedule.getLastEnqueuedAt()).isEqualTo(now);
        assertThat(schedule.getNextRunAt()).isEqualTo(Instant.parse("2026-12-04T23:00:00Z"));
    }

    @Test
    void activeRunSkipsNewRequestButStillAdvancesTheDailyOccurrence() {
        Instant now = Instant.parse("2026-12-03T23:00:00Z");
        var source = source("30303030000149", true, AccountingSourceType.QUESTOR);
        var schedule = schedules.saveAndFlush(new AccountingSyncSchedule(
                source,
                true,
                LocalTime.of(20, 0),
                ZoneId.of("America/Sao_Paulo"),
                AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY,
                now));

        runs.saveAndFlush(new SyncRun(
                source,
                java.util.UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                SyncRunMode.INITIAL,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 3),
                now.minusSeconds(30)));

        assertThat(service.enqueueDue(now, 25)).isZero();
        assertThat(runs.findAllByAccountingSourceId(
                source.getId(),
                PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        assertThat(schedule.getNextRunAt()).isEqualTo(Instant.parse("2026-12-04T23:00:00Z"));
        assertThat(schedule.getLastEnqueuedAt()).isNull();
    }

    @Test
    void inactiveOrNonQuestorSourceIsNotEnqueued() {
        Instant now = Instant.parse("2026-12-03T23:00:00Z");
        var inactive = source("30303030000157", false, AccountingSourceType.QUESTOR);
        var file = source("30303030000165", true, AccountingSourceType.FILE_IMPORT);

        schedules.saveAndFlush(new AccountingSyncSchedule(
                inactive, true, LocalTime.of(20, 0), ZoneId.of("America/Sao_Paulo"),
                AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY, now));
        schedules.saveAndFlush(new AccountingSyncSchedule(
                file, true, LocalTime.of(20, 0), ZoneId.of("America/Sao_Paulo"),
                AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY, now));

        assertThat(service.enqueueDue(now, 25)).isZero();
        assertThat(runs.count()).isZero();
    }

    private AccountingSource source(String taxId, boolean active, AccountingSourceType type) {
        var company = companies.saveAndFlush(new Company("Synthetic Schedule", taxId));
        return sources.saveAndFlush(new AccountingSource(
                company,
                type,
                type == AccountingSourceType.FILE_IMPORT ? null : "synthetic",
                active));
    }
}
