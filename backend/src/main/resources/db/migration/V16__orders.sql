CREATE SEQUENCE order_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE orders (
    id                        UUID PRIMARY KEY,
    order_number              VARCHAR(30)  NOT NULL,
    checkout_session_id       UUID         NOT NULL REFERENCES checkout_sessions (id),
    customer_id               UUID REFERENCES customers (id),
    contact_email             VARCHAR(254) NOT NULL,
    status                    VARCHAR(30)  NOT NULL,
    currency                  VARCHAR(3)   NOT NULL,
    items_subtotal_minor      BIGINT       NOT NULL,
    discount_minor            BIGINT       NOT NULL DEFAULT 0,
    shipping_minor            BIGINT       NOT NULL,
    total_minor               BIGINT       NOT NULL,
    tax_included_minor        BIGINT       NOT NULL,
    tax_breakdown             JSONB        NOT NULL,
    shipping_method_code      VARCHAR(30)  NOT NULL,
    shipping_method_name      VARCHAR(100) NOT NULL,
    carrier_code              VARCHAR(30)  NOT NULL,
    shipping_tax_rate_percent NUMERIC(5,2) NOT NULL,
    shipping_tax_minor        BIGINT       NOT NULL,
    estimated_days_min        INTEGER      NOT NULL,
    estimated_days_max        INTEGER      NOT NULL,
    shipping_address          JSONB        NOT NULL,
    billing_address           JSONB        NOT NULL,
    reservation_expires_at    TIMESTAMPTZ,
    payment_started_at        TIMESTAMPTZ,
    cancelled_at              TIMESTAMPTZ,
    cancel_reason             VARCHAR(30),
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_orders_number UNIQUE (order_number),
    CONSTRAINT uq_orders_checkout_session UNIQUE (checkout_session_id),
    CONSTRAINT chk_orders_status CHECK (status IN ('PENDING_PAYMENT','CONFIRMED','PROCESSING','PARTIALLY_FULFILLED','FULFILLED','CANCELLED','COMPLETED')),
    CONSTRAINT chk_orders_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_orders_email_lower CHECK (contact_email = lower(contact_email)),
    CONSTRAINT chk_orders_amounts CHECK (items_subtotal_minor >= 0 AND discount_minor >= 0 AND shipping_minor >= 0
        AND total_minor >= 0 AND tax_included_minor >= 0 AND shipping_tax_minor >= 0),
    CONSTRAINT chk_orders_total CHECK (total_minor = items_subtotal_minor - discount_minor + shipping_minor),
    CONSTRAINT chk_orders_days CHECK (estimated_days_min >= 1 AND estimated_days_max >= estimated_days_min),
    CONSTRAINT chk_orders_cancelled CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),
    CONSTRAINT chk_orders_cancel_reason CHECK (cancel_reason IS NULL OR cancel_reason IN ('CUSTOMER_REQUEST','PAYMENT_TIMEOUT','PAYMENT_FAILED','ADMIN'))
);
CREATE INDEX idx_orders_customer ON orders (customer_id, created_at DESC) WHERE customer_id IS NOT NULL;
CREATE INDEX idx_orders_auto_cancel ON orders (reservation_expires_at)
    WHERE status = 'PENDING_PAYMENT' AND payment_started_at IS NULL;

CREATE TABLE order_items (
    id                    UUID PRIMARY KEY,
    order_id              UUID         NOT NULL REFERENCES orders (id),
    line_no               INTEGER      NOT NULL,
    variant_id            UUID         NOT NULL REFERENCES product_variants (id),
    product_id            UUID         NOT NULL,
    product_name          VARCHAR(300) NOT NULL,
    variant_name          VARCHAR(200) NOT NULL,
    sku                   VARCHAR(64)  NOT NULL,
    attributes            JSONB        NOT NULL DEFAULT '{}'::jsonb,
    quantity              INTEGER      NOT NULL,
    list_unit_price_minor BIGINT       NOT NULL,
    unit_price_minor      BIGINT       NOT NULL,
    line_total_minor      BIGINT       NOT NULL,
    tax_rate_percent      NUMERIC(5,2) NOT NULL,
    line_tax_minor        BIGINT       NOT NULL,
    CONSTRAINT uq_order_items_line UNIQUE (order_id, line_no),
    CONSTRAINT chk_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_items_prices CHECK (list_unit_price_minor >= 0 AND unit_price_minor >= 0 AND line_tax_minor >= 0),
    CONSTRAINT chk_order_items_total CHECK (line_total_minor = unit_price_minor * quantity)
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

CREATE TABLE order_status_history (
    id          UUID PRIMARY KEY,
    order_id    UUID        NOT NULL REFERENCES orders (id),
    from_status VARCHAR(30),
    to_status   VARCHAR(30) NOT NULL,
    reason      VARCHAR(30),
    actor_type  VARCHAR(20) NOT NULL,
    actor_id    UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_order_history_actor CHECK (actor_type IN ('CUSTOMER','GUEST','ADMIN','SYSTEM'))
);
CREATE INDEX idx_order_history_order ON order_status_history (order_id, created_at);

CREATE TABLE order_access_tokens (
    id         UUID PRIMARY KEY,
    order_id   UUID        NOT NULL REFERENCES orders (id),
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_access_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_order_access_tokens_hash CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX idx_order_access_tokens_order ON order_access_tokens (order_id);
