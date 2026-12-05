CREATE TABLE asset_maintenances (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    asset_id UUID NOT NULL REFERENCES assets(id),
    maintenance_date DATE NOT NULL,
    description VARCHAR(250) NOT NULL,
    amount NUMERIC(19,2),
    odometer_km INTEGER,
    created_by_user_id UUID NOT NULL,
    updated_by_user_id UUID NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_asset_maintenance_amount CHECK (amount IS NULL OR amount >= 0),
    CONSTRAINT chk_asset_maintenance_odometer CHECK (odometer_km IS NULL OR odometer_km >= 0)
);

CREATE INDEX idx_asset_maintenances_company_asset_date
    ON asset_maintenances(company_id, asset_id, maintenance_date DESC, id);
