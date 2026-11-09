CREATE TABLE shipments (
    id                 UUID PRIMARY KEY,
    order_id           UUID         NOT NULL REFERENCES orders (id),
    provider           VARCHAR(30)  NOT NULL,
    carrier_code       VARCHAR(30)  NOT NULL,
    idempotency_key    VARCHAR(64)  NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    provider_reference VARCHAR(100),
    tracking_number    VARCHAR(100),
    label_url          VARCHAR(1000),
    failure_code       VARCHAR(50),
    requested_by       UUID REFERENCES admin_users (id),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    shipped_at         TIMESTAMPTZ,
    delivered_at       TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    CONSTRAINT uq_shipments_order_key UNIQUE (order_id, idempotency_key),
    CONSTRAINT chk_shipments_status CHECK (status IN ('REQUESTED','CREATED','IN_TRANSIT','DELIVERED','CANCELLED')),
    CONSTRAINT chk_shipments_key CHECK (idempotency_key ~ '^[A-Za-z0-9_-]{16,64}$')
);
CREATE UNIQUE INDEX uq_shipments_requested_per_order ON shipments (order_id) WHERE status = 'REQUESTED';
CREATE UNIQUE INDEX uq_shipments_tracking ON shipments (provider, tracking_number) WHERE tracking_number IS NOT NULL;
CREATE INDEX idx_shipments_order ON shipments (order_id, created_at DESC);

CREATE TABLE shipment_items (
    shipment_id   UUID    NOT NULL REFERENCES shipments (id),
    order_item_id UUID    NOT NULL REFERENCES order_items (id),
    quantity      INTEGER NOT NULL,
    PRIMARY KEY (shipment_id, order_item_id),
    CONSTRAINT chk_shipment_items_quantity CHECK (quantity > 0)
);

CREATE TABLE shipment_events (
    id                UUID PRIMARY KEY,
    provider          VARCHAR(30)  NOT NULL,
    provider_event_id VARCHAR(100) NOT NULL,
    shipment_id       UUID,
    event_type        VARCHAR(30)  NOT NULL,
    outcome           VARCHAR(30)  NOT NULL DEFAULT 'RECEIVED',
    payload           TEXT         NOT NULL,
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_shipment_events UNIQUE (provider, provider_event_id)
);

-- Rezervasyonun kısmen tüketilmesi/serbest bırakılması: kalan = quantity - consumed - released
ALTER TABLE stock_reservations
    ADD COLUMN consumed_quantity INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN released_quantity INTEGER NOT NULL DEFAULT 0;
ALTER TABLE stock_reservations ADD CONSTRAINT chk_reservations_consumed
    CHECK (consumed_quantity >= 0 AND released_quantity >= 0 AND consumed_quantity + released_quantity <= quantity);

ALTER TABLE stock_movements DROP CONSTRAINT chk_stock_movements_reason;
ALTER TABLE stock_movements ADD CONSTRAINT chk_stock_movements_reason
    CHECK (reason IN ('INITIAL_STOCK','RECEIVED','CORRECTION','DAMAGED','LOST','FOUND','RETURNED','SHIPPED'));
