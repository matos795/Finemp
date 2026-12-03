package com.finemp.accounting.sync.schedule;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(
        prefix = "finemp.sync.schedule",
        name = "enabled",
        havingValue = "true")
public class AccountingSyncScheduleConfiguration {
}
