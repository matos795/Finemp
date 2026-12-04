CREATE TABLE closing_checklist_items (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    competence_month DATE NOT NULL,
    title VARCHAR(240) NOT NULL,
    status VARCHAR(30) NOT NULL,
    responsible VARCHAR(160),
    notes TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_closing_checklist_competence_month
        CHECK (competence_month = date_trunc('month', competence_month)::date),
    CONSTRAINT chk_closing_checklist_status
        CHECK (status IN ('PENDING', 'DONE', 'NOT_APPLICABLE'))
);

CREATE INDEX idx_closing_checklist_company_competence
    ON closing_checklist_items(company_id, competence_month, created_at, id);
