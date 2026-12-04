CREATE TABLE closing_decisions (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    decision_on DATE NOT NULL,
    objective VARCHAR(500) NOT NULL,
    responsible VARCHAR(160),
    status VARCHAR(30) NOT NULL,
    start_on DATE,
    end_on DATE,
    notes TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_closing_decision_status
        CHECK (status IN ('OPEN', 'DONE', 'CANCELED')),
    CONSTRAINT chk_closing_decision_dates
        CHECK (end_on IS NULL OR start_on IS NULL OR end_on >= start_on)
);

CREATE INDEX idx_closing_decisions_company_date
    ON closing_decisions(company_id, decision_on DESC, id);

ALTER TABLE client_success_actions
    ADD COLUMN decision_id UUID NULL REFERENCES closing_decisions(id);

CREATE INDEX idx_client_success_actions_decision
    ON client_success_actions(decision_id);
