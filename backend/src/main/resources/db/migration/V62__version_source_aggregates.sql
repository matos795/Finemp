-- Aggregate datasets from an external accounting source are snapshots of source state.
-- A later SyncRun may legitimately change them after retroactive accounting entries.
-- Historical revisions remain immutable; exactly one revision per natural identity stays current.

ALTER TABLE accounting_daily_debit_credit_totals
    ADD COLUMN published_by_sync_run_id UUID,
    ADD COLUMN published_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN superseded_by_sync_run_id UUID,
    ADD COLUMN superseded_at TIMESTAMP WITH TIME ZONE,
    ADD CONSTRAINT fk_daily_totals_published_by_run
        FOREIGN KEY (published_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT fk_daily_totals_superseded_by_run
        FOREIGN KEY (superseded_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT ck_daily_totals_supersession_pair
        CHECK ((superseded_at IS NULL) = (superseded_by_sync_run_id IS NULL));

ALTER TABLE accounting_daily_debit_credit_totals
    DROP CONSTRAINT uk_daily_debit_credit_totals_identity;

CREATE UNIQUE INDEX ux_daily_debit_credit_totals_current
    ON accounting_daily_debit_credit_totals(
        accounting_source_id,
        establishment_code,
        source_account_id,
        day,
        entry_type_code)
    WHERE superseded_at IS NULL;

CREATE INDEX ix_daily_debit_credit_totals_current_scope
    ON accounting_daily_debit_credit_totals(accounting_source_id, day)
    WHERE superseded_at IS NULL;


ALTER TABLE accounting_monthly_debit_credit_totals
    ADD COLUMN published_by_sync_run_id UUID,
    ADD COLUMN published_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN superseded_by_sync_run_id UUID,
    ADD COLUMN superseded_at TIMESTAMP WITH TIME ZONE,
    ADD CONSTRAINT fk_monthly_totals_published_by_run
        FOREIGN KEY (published_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT fk_monthly_totals_superseded_by_run
        FOREIGN KEY (superseded_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT ck_monthly_totals_supersession_pair
        CHECK ((superseded_at IS NULL) = (superseded_by_sync_run_id IS NULL));

ALTER TABLE accounting_monthly_debit_credit_totals
    DROP CONSTRAINT uk_monthly_debit_credit_totals_identity;

CREATE UNIQUE INDEX ux_monthly_debit_credit_totals_current
    ON accounting_monthly_debit_credit_totals(
        accounting_source_id,
        establishment_code,
        source_account_id,
        month_start,
        entry_type_code)
    WHERE superseded_at IS NULL;

CREATE INDEX ix_monthly_debit_credit_totals_current_scope
    ON accounting_monthly_debit_credit_totals(accounting_source_id, month_start)
    WHERE superseded_at IS NULL;


ALTER TABLE accounting_trial_balance_snapshots
    ADD COLUMN published_by_sync_run_id UUID,
    ADD COLUMN published_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN superseded_by_sync_run_id UUID,
    ADD COLUMN superseded_at TIMESTAMP WITH TIME ZONE,
    ADD CONSTRAINT fk_trial_balance_published_by_run
        FOREIGN KEY (published_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT fk_trial_balance_superseded_by_run
        FOREIGN KEY (superseded_by_sync_run_id) REFERENCES sync_runs(id),
    ADD CONSTRAINT ck_trial_balance_supersession_pair
        CHECK ((superseded_at IS NULL) = (superseded_by_sync_run_id IS NULL));

ALTER TABLE accounting_trial_balance_snapshots
    DROP CONSTRAINT uk_trial_balance_snapshot_period;

CREATE UNIQUE INDEX ux_trial_balance_snapshot_current_period
    ON accounting_trial_balance_snapshots(accounting_source_id, period_start, period_end)
    WHERE superseded_at IS NULL;

CREATE INDEX ix_trial_balance_snapshot_current_lookup
    ON accounting_trial_balance_snapshots(accounting_source_id, period_end DESC, period_start DESC)
    WHERE superseded_at IS NULL;
