-- #896: vínculo auditável cobrança gerada ↔ lançamento financeiro.
-- Fatos comerciais permanecem na cobrança; classificação/baixa ficam no FinancialEntry.
ALTER TABLE billing_occurrences
    ADD CONSTRAINT uq_billing_occurrences_company_id UNIQUE (company_id, id);

CREATE TABLE billing_occurrence_entry_links (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    billing_occurrence_id UUID NOT NULL,
    financial_entry_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by_user_id UUID NOT NULL REFERENCES user_accounts(id),

    CONSTRAINT fk_billing_occurrence_entry_links_occurrence
        FOREIGN KEY (company_id, billing_occurrence_id)
        REFERENCES billing_occurrences(company_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_billing_occurrence_entry_links_entry
        FOREIGN KEY (company_id, financial_entry_id)
        REFERENCES financial_entries(company_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_billing_occurrence_entry_links_occurrence
        UNIQUE (billing_occurrence_id),
    CONSTRAINT uq_billing_occurrence_entry_links_entry
        UNIQUE (financial_entry_id)
);

CREATE INDEX idx_billing_occurrence_entry_links_company
    ON billing_occurrence_entry_links(company_id, billing_occurrence_id);
