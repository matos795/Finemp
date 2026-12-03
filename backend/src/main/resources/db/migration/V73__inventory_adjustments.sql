CREATE SEQUENCE inventory_adjustment_movement_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE inventory_adjustments (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    product_id UUID NOT NULL REFERENCES inventory_products(id),
    movement_sequence BIGINT NOT NULL DEFAULT nextval('inventory_adjustment_movement_seq'),
    adjustment_date DATE NOT NULL,
    type VARCHAR(16) NOT NULL,
    quantity_delta NUMERIC(19,3) NOT NULL,
    unit_cost NUMERIC(19,4),
    reason VARCHAR(120) NOT NULL,
    note VARCHAR(500),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_inventory_adjustments_sequence UNIQUE (movement_sequence),
    CONSTRAINT ck_inventory_adjustments_type CHECK (type IN ('COUNT', 'INBOUND', 'OUTBOUND')),
    CONSTRAINT ck_inventory_adjustments_reason CHECK (char_length(trim(reason)) >= 2),
    CONSTRAINT ck_inventory_adjustments_values CHECK (
        (type = 'INBOUND' AND quantity_delta > 0 AND unit_cost IS NOT NULL AND unit_cost > 0)
        OR (type = 'OUTBOUND' AND quantity_delta < 0 AND unit_cost IS NULL)
        OR (type = 'COUNT' AND unit_cost IS NULL)
    )
);

CREATE INDEX idx_inventory_adjustments_company_product_date_sequence
    ON inventory_adjustments(company_id, product_id, adjustment_date, movement_sequence);
