ALTER TABLE payments
    ADD COLUMN refunded_minor       BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN refund_pending_minor BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN reviewed_at          TIMESTAMPTZ,
    ADD COLUMN review_note          VARCHAR(500);
ALTER TABLE payments ADD CONSTRAINT chk_payments_refund_amounts
    CHECK (refunded_minor >= 0 AND refund_pending_minor >= 0 AND refunded_minor + refund_pending_minor <= amount_minor);

CREATE TABLE refunds (
    id                 UUID PRIMARY KEY,
    payment_id         UUID         NOT NULL REFERENCES payments (id),
    order_id           UUID         NOT NULL REFERENCES orders (id),
    kind               VARCHAR(10)  NOT NULL,
    amount_minor       BIGINT       NOT NULL,
    shipping_minor     BIGINT       NOT NULL DEFAULT 0,
    currency           VARCHAR(3)   NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    idempotency_key    VARCHAR(64)  NOT NULL,
    reason             VARCHAR(30)  NOT NULL,
    note               VARCHAR(500),
    provider_reference VARCHAR(100),
    failure_code       VARCHAR(50),
    requested_by       UUID REFERENCES admin_users (id),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at       TIMESTAMPTZ,
    CONSTRAINT uq_refunds_payment_key UNIQUE (payment_id, idempotency_key),
    CONSTRAINT chk_refunds_kind CHECK (kind IN ('ITEMS','REMAINDER')),
    CONSTRAINT chk_refunds_status CHECK (status IN ('INITIATED','PENDING','SUCCEEDED','FAILED')),
    CONSTRAINT chk_refunds_amount CHECK (amount_minor > 0 AND shipping_minor >= 0 AND shipping_minor <= amount_minor),
    CONSTRAINT chk_refunds_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_refunds_key CHECK (idempotency_key ~ '^[A-Za-z0-9_-]{16,64}$'),
    CONSTRAINT chk_refunds_reason CHECK (reason IN ('CUSTOMER_REQUEST','DEFECTIVE_PRODUCT','WRONG_ITEM','PRICE_ADJUSTMENT',
        'DUPLICATE_PAYMENT','ORDER_CANCELLED','OTHER'))
);
-- Bir ödemede aynı anda en fazla bir açık iade.
CREATE UNIQUE INDEX uq_refunds_open_per_payment ON refunds (payment_id) WHERE status IN ('INITIATED','PENDING');
CREATE INDEX idx_refunds_order ON refunds (order_id, created_at DESC);
CREATE INDEX idx_refunds_open ON refunds (created_at) WHERE status IN ('INITIATED','PENDING');

CREATE TABLE refund_items (
    refund_id          UUID    NOT NULL REFERENCES refunds (id),
    order_item_id      UUID    NOT NULL REFERENCES order_items (id),
    quantity           INTEGER NOT NULL,
    amount_minor       BIGINT  NOT NULL,
    restocked_quantity INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (refund_id, order_item_id),
    CONSTRAINT chk_refund_items_quantity CHECK (quantity > 0 AND amount_minor >= 0),
    CONSTRAINT chk_refund_items_restocked CHECK (restocked_quantity >= 0 AND restocked_quantity <= quantity)
);

-- İade edilen ürünün stoğa alınması için yeni neden.
ALTER TABLE stock_movements DROP CONSTRAINT chk_stock_movements_reason;
ALTER TABLE stock_movements ADD CONSTRAINT chk_stock_movements_reason
    CHECK (reason IN ('INITIAL_STOCK','RECEIVED','CORRECTION','DAMAGED','LOST','FOUND','RETURNED'));
