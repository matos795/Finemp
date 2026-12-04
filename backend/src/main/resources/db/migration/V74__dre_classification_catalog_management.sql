ALTER TABLE dre_classifications
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN system_seed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE INDEX idx_dre_classifications_active
    ON dre_classifications (active);
