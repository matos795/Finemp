CREATE TABLE managerial_balance_adjustments (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    adjustment_group VARCHAR(48) NOT NULL,
    description VARCHAR(160) NOT NULL,
    amount NUMERIC(19,2) NOT NULL,
    valid_from DATE NOT NULL,
    valid_until DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_managerial_balance_adjustment_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_managerial_balance_adjustment_validity CHECK (valid_until IS NULL OR valid_until >= valid_from)
);

CREATE INDEX ix_managerial_balance_adjustments_company_active
    ON managerial_balance_adjustments(company_id, active);

CREATE INDEX ix_managerial_balance_adjustments_company_validity
    ON managerial_balance_adjustments(company_id, valid_from, valid_until);
