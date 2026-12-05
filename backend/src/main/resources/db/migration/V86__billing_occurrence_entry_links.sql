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


-- O vínculo representa a origem comercial congelada. Uma edição posterior do lançamento
-- pode alterar classificação e metadados financeiros, mas não os fatos da cobrança.
CREATE FUNCTION billing_linked_entry_must_keep_occurrence_facts() RETURNS trigger AS $$
DECLARE
    occurrence billing_occurrences%ROWTYPE;
BEGIN
    SELECT billing.*
      INTO occurrence
      FROM billing_occurrence_entry_links link
      JOIN billing_occurrences billing
        ON billing.company_id = link.company_id
       AND billing.id = link.billing_occurrence_id
     WHERE link.company_id = NEW.company_id
       AND link.financial_entry_id = NEW.id;

    IF FOUND AND (
           NEW.direction::text IS DISTINCT FROM occurrence.direction
        OR NEW.description IS DISTINCT FROM occurrence.description
        OR NEW.nominal_amount IS DISTINCT FROM occurrence.amount
        OR NEW.competence IS DISTINCT FROM occurrence.competence
        OR NEW.due_date IS DISTINCT FROM occurrence.due_date
        OR NEW.business_partner_id IS DISTINCT FROM occurrence.contract_id
    ) THEN
        -- partner is checked separately below via the contract because occurrence stores contract_id.
        NULL;
    END IF;

    IF FOUND THEN
        IF NEW.direction::text IS DISTINCT FROM occurrence.direction
            OR NEW.description IS DISTINCT FROM occurrence.description
            OR NEW.nominal_amount IS DISTINCT FROM occurrence.amount
            OR NEW.competence IS DISTINCT FROM occurrence.competence
            OR NEW.due_date IS DISTINCT FROM occurrence.due_date
            OR NEW.business_partner_id IS DISTINCT FROM (
                SELECT business_partner_id
                  FROM contracts
                 WHERE id = occurrence.contract_id
                   AND company_id = occurrence.company_id
            ) THEN
            RAISE EXCEPTION 'Lançamento vinculado a cobrança deve preservar os fatos comerciais.'
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_billing_linked_entry_keep_occurrence_facts
    BEFORE UPDATE OF direction, description, nominal_amount, competence, due_date, business_partner_id
    ON financial_entries
    FOR EACH ROW
    EXECUTE FUNCTION billing_linked_entry_must_keep_occurrence_facts();
