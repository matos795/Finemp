package com.finemp.accounting.sync.schedule;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "finemp.sync.schedule",
        name = "enabled",
        havingValue = "true")
public class AccountingSyncSchedulePoller {

    private final AccountingSyncScheduleService service;
    private final Clock clock;

    public AccountingSyncSchedulePoller(AccountingSyncScheduleService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${finemp.sync.schedule.poll-delay-ms:30000}")
    public void poll() {
        service.enqueueDue(clock.instant(), 25);
    }
}
