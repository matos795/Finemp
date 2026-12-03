CREATE TABLE inventory_products (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    sku VARCHAR(40),
    description VARCHAR(150) NOT NULL,
    unit VARCHAR(10) NOT NULL,
    sale_price NUMERIC(19,2) NOT NULL DEFAULT 0,
    minimum_quantity NUMERIC(19,3) NOT NULL DEFAULT 0,
    ncm VARCHAR(10),
    ean VARCHAR(14),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_inventory_products_description CHECK (char_length(trim(description)) >= 2),
    CONSTRAINT ck_inventory_products_unit CHECK (char_length(trim(unit)) >= 1),
    CONSTRAINT ck_inventory_products_sale_price CHECK (sale_price >= 0),
    CONSTRAINT ck_inventory_products_minimum_quantity CHECK (minimum_quantity >= 0)
);

CREATE UNIQUE INDEX uq_inventory_products_company_sku
    ON inventory_products(company_id, lower(trim(sku)))
    WHERE sku IS NOT NULL AND trim(sku) <> '';

CREATE INDEX idx_inventory_products_company_active
    ON inventory_products(company_id, active);

CREATE INDEX idx_inventory_products_company_description
    ON inventory_products(company_id, lower(description));
