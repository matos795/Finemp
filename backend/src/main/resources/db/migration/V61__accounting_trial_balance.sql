CREATE TABLE accounting_trial_balance_snapshots (
    id UUID NOT NULL,
    accounting_source_id UUID NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,

    CONSTRAINT pk_accounting_trial_balance_snapshots PRIMARY KEY (id),
    CONSTRAINT uk_trial_balance_snapshot_period
        UNIQUE (accounting_source_id, period_start, period_end),
    CONSTRAINT uk_trial_balance_snapshot_source_id
        UNIQUE (id, accounting_source_id),
    CONSTRAINT fk_trial_balance_snapshot_source
        FOREIGN KEY (accounting_source_id)
        REFERENCES accounting_sources (id),
    CONSTRAINT ck_trial_balance_snapshot_period
        CHECK (period_end >= period_start)
);

CREATE TABLE accounting_trial_balance_rows (
    id UUID NOT NULL,
    snapshot_id UUID NOT NULL,
    accounting_source_id UUID NOT NULL,
    source_account_id VARCHAR(255) NOT NULL,
    opening_balance NUMERIC(19,4) NOT NULL,
    debit_total NUMERIC(19,4) NOT NULL,
    credit_total NUMERIC(19,4) NOT NULL,
    movement NUMERIC(19,4) NOT NULL,
    closing_balance NUMERIC(19,4) NOT NULL,

    CONSTRAINT pk_accounting_trial_balance_rows PRIMARY KEY (id),
    CONSTRAINT uk_trial_balance_row_identity
        UNIQUE (snapshot_id, source_account_id),
    CONSTRAINT fk_trial_balance_row_snapshot
        FOREIGN KEY (snapshot_id, accounting_source_id)
        REFERENCES accounting_trial_balance_snapshots (id, accounting_source_id),
    CONSTRAINT fk_trial_balance_row_account
        FOREIGN KEY (accounting_source_id, source_account_id)
        REFERENCES accounting_accounts (accounting_source_id, external_account_id),
    CONSTRAINT ck_trial_balance_row_non_negative_turnover
        CHECK (debit_total >= 0 AND credit_total >= 0)
);

CREATE INDEX idx_trial_balance_snapshot_lookup
    ON accounting_trial_balance_snapshots(accounting_source_id, period_start, period_end);

CREATE INDEX idx_trial_balance_rows_snapshot
    ON accounting_trial_balance_rows(snapshot_id, source_account_id);
