-- #697: configuração Company-scoped de capital de giro, espelhando a referência executável
-- (E.pme = dias inteiros >= 0; E.ncgCfg.estoque = R$ com 2 casas, só "informado" quando > 0).
-- NULL significa "não configurado"; nenhum padrão é inventado.
CREATE TABLE financial_working_capital_settings (
    company_id UUID PRIMARY KEY REFERENCES companies(id),
    inventory_days INTEGER CHECK (inventory_days BETWEEN 0 AND 3650),
    informed_inventory_amount NUMERIC(18,2) CHECK (informed_inventory_amount > 0),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0)
);

ALTER TABLE access_audit_events ADD CONSTRAINT ck_working_capital_settings_audit_context CHECK(
    action <> 'FINANCIAL_WORKING_CAPITAL_SETTINGS_UPDATED' OR
    (resource_type='FINANCIAL_WORKING_CAPITAL_SETTINGS' AND resource_id IS NOT NULL AND resource_id=company_id
     AND command_id IS NOT NULL AND company_id IS NOT NULL AND actor_user_account_id IS NOT NULL
     AND before_state IS NOT NULL AND after_state IS NOT NULL) IS TRUE
);
