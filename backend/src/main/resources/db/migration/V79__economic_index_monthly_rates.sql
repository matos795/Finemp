-- Taxas mensais de índices econômicos (#804, parte de #709).
-- Série pública oficial: global, não pertence a Company. Mês ausente continua ausente.
CREATE TABLE economic_index_monthly_rates (
    id UUID PRIMARY KEY,
    index_type VARCHAR(10) NOT NULL,
    reference_month DATE NOT NULL,
    rate_percent NUMERIC(12,6) NOT NULL,
    origin VARCHAR(10) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT ck_economic_index_rates_type CHECK (index_type IN ('IPCA','IGP_M','INPC','INCC','IGP_DI')),
    CONSTRAINT ck_economic_index_rates_month CHECK (EXTRACT(DAY FROM reference_month) = 1),
    CONSTRAINT ck_economic_index_rates_origin CHECK (origin IN ('BCB_SGS','MANUAL')),
    CONSTRAINT uq_economic_index_rates_type_month UNIQUE (index_type, reference_month)
);
