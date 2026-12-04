-- #810: histórico de reajustes aplicados ao contrato (fato datado, nunca apagado).
CREATE TABLE contract_adjustments (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    contract_id UUID NOT NULL REFERENCES contracts(id) ON DELETE RESTRICT,
    adjustment_date DATE NOT NULL,
    index_type VARCHAR(20),
    percent NUMERIC(9,4) NOT NULL,
    from_amount NUMERIC(19,2) NOT NULL,
    to_amount NUMERIC(19,2) NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL,
    applied_by UUID NOT NULL REFERENCES user_accounts(id),
    CONSTRAINT ck_contract_adjustment_percent CHECK (percent BETWEEN -100 AND 100),
    CONSTRAINT ck_contract_adjustment_amounts CHECK (from_amount >= 0 AND to_amount >= 0),
    CONSTRAINT ck_contract_adjustment_index CHECK (
        index_type IS NULL OR index_type IN ('IPCA','IGP_M','INPC','INCC','IGP_DI')),
    CONSTRAINT uq_contract_adjustment_date UNIQUE (contract_id, adjustment_date)
);

CREATE INDEX idx_contract_adjustments_company_contract
    ON contract_adjustments(company_id, contract_id, adjustment_date);
