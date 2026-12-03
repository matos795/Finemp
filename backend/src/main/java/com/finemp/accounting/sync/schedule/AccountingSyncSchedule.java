package com.finemp.accounting.sync.schedule;

import com.finemp.accounting.source.AccountingSource;
import jakarta.persistence.*;
import java.time.*;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounting_sync_schedules")
public class AccountingSyncSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "accounting_source_id", nullable = false, updatable = false)
    private AccountingSource accountingSource;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "local_time", nullable = false)
    private LocalTime localTime;

    @Column(name = "zone_id", nullable = false, length = 80)
    private String zoneId;

    @Enumerated(EnumType.STRING)
    @Column(name = "window_strategy", nullable = false, length = 40)
    private AccountingSyncWindowStrategy windowStrategy;

    @Column(name = "next_run_at", nullable = false)
    private Instant nextRunAt;

    @Column(name = "last_enqueued_at")
    private Instant lastEnqueuedAt;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AccountingSyncSchedule() {
    }

    public AccountingSyncSchedule(
            AccountingSource accountingSource,
            boolean enabled,
            LocalTime localTime,
            ZoneId zoneId,
            AccountingSyncWindowStrategy windowStrategy,
            Instant nextRunAt) {
        this.accountingSource = Objects.requireNonNull(accountingSource);
        this.enabled = enabled;
        this.localTime = Objects.requireNonNull(localTime);
        this.zoneId = Objects.requireNonNull(zoneId).getId();
        this.windowStrategy = Objects.requireNonNull(windowStrategy);
        this.nextRunAt = Objects.requireNonNull(nextRunAt);
    }

    public void advanceAfter(Instant dueAt, Instant now) {
        ZoneId zone = ZoneId.of(zoneId);
        ZonedDateTime localDue = dueAt.atZone(zone);
        LocalDate nextDate = localDue.toLocalDate().plusDays(1);
        ZonedDateTime next = ZonedDateTime.of(nextDate, localTime, zone);
        while (!next.toInstant().isAfter(now)) {
            nextDate = nextDate.plusDays(1);
            next = ZonedDateTime.of(nextDate, localTime, zone);
        }
        nextRunAt = next.toInstant();
    }

    public void markEnqueued(Instant at) {
        lastEnqueuedAt = Objects.requireNonNull(at);
    }

    public void reconfigure(
            boolean enabled,
            LocalTime localTime,
            ZoneId zoneId,
            Instant nextRunAt) {
        this.enabled = enabled;
        this.localTime = Objects.requireNonNull(localTime);
        this.zoneId = Objects.requireNonNull(zoneId).getId();
        this.windowStrategy = AccountingSyncWindowStrategy.CURRENT_MONTH_TO_TODAY;
        this.nextRunAt = Objects.requireNonNull(nextRunAt);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public AccountingSource getAccountingSource() { return accountingSource; }
    public boolean isEnabled() { return enabled; }
    public LocalTime getLocalTime() { return localTime; }
    public ZoneId getZoneId() { return ZoneId.of(zoneId); }
    public AccountingSyncWindowStrategy getWindowStrategy() { return windowStrategy; }
    public Instant getNextRunAt() { return nextRunAt; }
    public Instant getLastEnqueuedAt() { return lastEnqueuedAt; }
    public long getVersion() { return version; }
}
