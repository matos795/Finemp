-- #717 (decisão B da #714): forma efetiva da baixa, separada da forma planejada do lançamento.
-- Baixas anteriores ficam NULL (forma efetiva desconhecida): nada é copiado de payment_method.
ALTER TABLE financial_entries ADD COLUMN settlement_payment_method VARCHAR(80);
ALTER TABLE financial_entries ADD CONSTRAINT ck_financial_entry_settlement_payment_method CHECK(
    settlement_payment_method IS NULL
    OR (payment_date IS NOT NULL AND btrim(settlement_payment_method) <> '' AND settlement_payment_method = btrim(settlement_payment_method))
);
