-- #383: periodicidade numérica (meses) e vencimento no mês seguinte nos contratos,
-- e ocorrências de cobrança persistidas por contrato + competência.
ALTER TABLE contracts
    ADD COLUMN billing_period_months INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN due_next_month BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_contract_billing_period CHECK (billing_period_months IN (1, 2, 3, 6, 12));

CREATE TABLE billing_occurrences (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    contract_id UUID NOT NULL REFERENCES contracts(id) ON DELETE RESTRICT,
    competence DATE NOT NULL,
    due_date DATE NOT NULL,
    amount NUMERIC(19,2) NOT NULL,
    direction VARCHAR(20) NOT NULL,
    description VARCHAR(255) NOT NULL,
    billing_period_months INTEGER NOT NULL,
    contract_version BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'GENERATED',
    generated_by UUID REFERENCES user_accounts(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_billing_occurrence_contract_competence UNIQUE (company_id, contract_id, competence),
    CONSTRAINT ck_billing_occurrence_competence CHECK (EXTRACT(DAY FROM competence) = 1),
    CONSTRAINT ck_billing_occurrence_amount CHECK (amount >= 0),
    CONSTRAINT ck_billing_occurrence_direction CHECK (direction IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_billing_occurrence_period CHECK (billing_period_months IN (1, 2, 3, 6, 12)),
    CONSTRAINT ck_billing_occurrence_status CHECK (status IN ('GENERATED'))
);

CREATE INDEX idx_billing_occurrences_company_competence
    ON billing_occurrences(company_id, competence);

CREATE INDEX idx_billing_occurrences_contract
    ON billing_occurrences(contract_id);
