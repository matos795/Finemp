ALTER TABLE sync_runs
    ALTER COLUMN requested_by_user_id DROP NOT NULL;

ALTER TABLE sync_runs
    ADD COLUMN request_actor_type VARCHAR(20) NOT NULL DEFAULT 'USER';

ALTER TABLE sync_runs
    ADD CONSTRAINT ck_sync_run_request_actor
    CHECK (
        (request_actor_type = 'USER' AND requested_by_user_id IS NOT NULL)
        OR (request_actor_type = 'SYSTEM' AND requested_by_user_id IS NULL)
    );

CREATE TABLE accounting_sync_schedules (
    id UUID PRIMARY KEY,
    accounting_source_id UUID NOT NULL REFERENCES accounting_sources(id),
    enabled BOOLEAN NOT NULL,
    local_time TIME NOT NULL,
    zone_id VARCHAR(80) NOT NULL,
    window_strategy VARCHAR(40) NOT NULL,
    next_run_at TIMESTAMPTZ NOT NULL,
    last_enqueued_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_accounting_sync_schedule_source UNIQUE (accounting_source_id),
    CONSTRAINT ck_accounting_sync_schedule_strategy
        CHECK (window_strategy IN ('CURRENT_MONTH_TO_TODAY')),
    CONSTRAINT ck_accounting_sync_schedule_zone
        CHECK (char_length(trim(zone_id)) > 0)
);

CREATE INDEX ix_accounting_sync_schedule_due
    ON accounting_sync_schedules(next_run_at, id)
    WHERE enabled = TRUE;
