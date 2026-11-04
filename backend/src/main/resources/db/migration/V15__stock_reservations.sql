CREATE TABLE stock_reservations (
    id                UUID PRIMARY KEY,
    reference_id      UUID        NOT NULL,
    inventory_item_id UUID        NOT NULL REFERENCES inventory_items (id),
    quantity          INTEGER     NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    on_hold           BOOLEAN     NOT NULL DEFAULT FALSE,
    expires_at        TIMESTAMPTZ,
    closed_at         TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_stock_reservations_quantity CHECK (quantity > 0),
    CONSTRAINT chk_stock_reservations_status CHECK (status IN ('ACTIVE','COMMITTED','RELEASED','EXPIRED')),
    CONSTRAINT chk_stock_reservations_expiry CHECK (status <> 'ACTIVE' OR expires_at IS NOT NULL),
    CONSTRAINT chk_stock_reservations_hold CHECK (NOT on_hold OR status = 'ACTIVE'),
    CONSTRAINT chk_stock_reservations_closed CHECK ((status IN ('RELEASED','EXPIRED')) = (closed_at IS NOT NULL))
);

-- Bir referansın bir stok satırında en fazla bir açık rezervasyonu olabilir.
CREATE UNIQUE INDEX uq_stock_reservations_open ON stock_reservations (reference_id, inventory_item_id)
    WHERE status IN ('ACTIVE','COMMITTED');
CREATE INDEX idx_stock_reservations_reference ON stock_reservations (reference_id);
CREATE INDEX idx_stock_reservations_item_open ON stock_reservations (inventory_item_id)
    WHERE status IN ('ACTIVE','COMMITTED');
CREATE INDEX idx_stock_reservations_due ON stock_reservations (expires_at)
    WHERE status = 'ACTIVE' AND NOT on_hold;
