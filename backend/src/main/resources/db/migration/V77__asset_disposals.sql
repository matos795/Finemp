-- Baixa/alienação de bens como fato datado (#783).
-- A reversão não apaga a linha: marca reversed_at/reversed_by_user_id para auditoria.
CREATE TABLE asset_disposals (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    asset_id UUID NOT NULL REFERENCES assets(id),
    disposal_date DATE NOT NULL,
    reason VARCHAR(20) NOT NULL,
    amount NUMERIC(19,2) NOT NULL,
    buyer_partner_id UUID REFERENCES business_partners(id),
    created_at TIMESTAMPTZ NOT NULL,
    created_by_user_id UUID NOT NULL REFERENCES user_accounts(id),
    reversed_at TIMESTAMPTZ,
    reversed_by_user_id UUID REFERENCES user_accounts(id),
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT ck_asset_disposals_reason CHECK (
        reason IN ('SALE','TRADE_IN','SCRAP','LOSS','DONATION')
    ),
    CONSTRAINT ck_asset_disposals_amount CHECK (
        (reason IN ('SALE','TRADE_IN') AND amount > 0)
        OR (reason IN ('SCRAP','LOSS','DONATION') AND amount = 0 AND buyer_partner_id IS NULL)
    ),
    CONSTRAINT ck_asset_disposals_reversal CHECK (
        (reversed_at IS NULL) = (reversed_by_user_id IS NULL)
    )
);

-- No máximo uma baixa vigente por bem.
CREATE UNIQUE INDEX uq_asset_disposals_active
    ON asset_disposals(asset_id)
    WHERE reversed_at IS NULL;

CREATE INDEX idx_asset_disposals_company_asset
    ON asset_disposals(company_id, asset_id);

CREATE INDEX idx_asset_disposals_company_buyer
    ON asset_disposals(company_id, buyer_partner_id);
