CREATE TABLE client_success_actions (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    title VARCHAR(240) NOT NULL,
    description TEXT,
    responsible VARCHAR(160) NOT NULL,
    status VARCHAR(30) NOT NULL,
    start_on DATE,
    due_on DATE,
    completed_at TIMESTAMPTZ,
    notes TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_client_success_action_status
        CHECK (status IN ('OPEN', 'IN_PROGRESS', 'DONE', 'CANCELED')),
    CONSTRAINT chk_client_success_action_dates
        CHECK (start_on IS NULL OR due_on IS NULL OR due_on >= start_on)
);

CREATE INDEX idx_client_success_actions_company_status_due
    ON client_success_actions(company_id, status, due_on, created_at, id);
