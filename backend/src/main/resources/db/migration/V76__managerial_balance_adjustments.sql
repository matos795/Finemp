CREATE TABLE managerial_balance_adjustments (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    description VARCHAR(160) NOT NULL,
    adjustment_group VARCHAR(32) NOT NULL,
    amount NUMERIC(19,2) NOT NULL,
    valid_from DATE NOT NULL,
    valid_until DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_managerial_balance_adjustments_description
        CHECK (char_length(trim(description)) >= 2),
    CONSTRAINT ck_managerial_balance_adjustments_group
        CHECK (adjustment_group IN (
            'OUTROS_CREDITOS',
            'BENS_DIREITOS',
            'OUTRAS_OBRIGACOES_CP',
            'OUTRAS_OBRIGACOES_LP'
        )),
    CONSTRAINT ck_managerial_balance_adjustments_amount
        CHECK (amount > 0),
    CONSTRAINT ck_managerial_balance_adjustments_validity
        CHECK (valid_until IS NULL OR valid_until >= valid_from)
);

CREATE INDEX idx_managerial_balance_adjustments_company_active_validity
    ON managerial_balance_adjustments(company_id, active, valid_from, valid_until);
