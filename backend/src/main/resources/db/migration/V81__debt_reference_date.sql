-- V81 follows V80__contract_adjustments.sql; keep Flyway order deterministic.
ALTER TABLE debt_agreements
    ADD COLUMN reference_date DATE;
