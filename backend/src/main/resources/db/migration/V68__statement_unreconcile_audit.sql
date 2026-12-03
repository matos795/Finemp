-- #698: desconciliar é auditado com o mesmo contexto obrigatório da conciliação.
ALTER TABLE access_audit_events ADD CONSTRAINT ck_statement_unreconcile_audit_context CHECK(
    action <> 'FINANCIAL_STATEMENT_UNRECONCILED' OR
    (resource_type='FINANCIAL_STATEMENT_ITEM' AND resource_id IS NOT NULL AND command_id IS NOT NULL
     AND company_id IS NOT NULL AND actor_user_account_id IS NOT NULL AND before_state IS NOT NULL AND after_state IS NOT NULL) IS TRUE
);
