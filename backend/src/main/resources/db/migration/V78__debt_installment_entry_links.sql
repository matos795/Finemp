-- Vínculo auditável parcela de dívida ↔ lançamento financeiro (#772).
-- O pagamento é fato do FinancialEntry; a parcela não grava "paga".
-- Na referência cada parcela gera até dois lançamentos: principal e juros.
CREATE TABLE debt_installment_entry_links (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    debt_installment_id UUID NOT NULL REFERENCES debt_installments(id) ON DELETE RESTRICT,
    financial_entry_id UUID NOT NULL,
    component VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by_user_id UUID NOT NULL REFERENCES user_accounts(id),

    CONSTRAINT fk_debt_installment_entry_links_entry
        FOREIGN KEY (company_id, financial_entry_id)
        REFERENCES financial_entries(company_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_debt_installment_entry_links_component
        CHECK (component IN ('PRINCIPAL', 'INTEREST')),
    CONSTRAINT uq_debt_installment_entry_links_entry UNIQUE (financial_entry_id),
    CONSTRAINT uq_debt_installment_entry_links_component UNIQUE (debt_installment_id, component)
);

CREATE INDEX idx_debt_installment_entry_links_company
    ON debt_installment_entry_links(company_id, debt_installment_id);
