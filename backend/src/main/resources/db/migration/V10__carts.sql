CREATE TABLE carts (
    id             UUID PRIMARY KEY,
    customer_id    UUID REFERENCES customers (id),
    guest_key_hash VARCHAR(64),
    status         VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Sepetin sahibi ya müşteridir ya misafir anahtarı; ikisi birden ya da hiçbiri olamaz.
    CONSTRAINT chk_carts_owner CHECK ((customer_id IS NOT NULL) <> (guest_key_hash IS NOT NULL)),
    CONSTRAINT chk_carts_status CHECK (status IN ('ACTIVE','CONVERTED')),
    CONSTRAINT chk_carts_hash CHECK (guest_key_hash IS NULL OR guest_key_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_carts_guest_expiry CHECK (customer_id IS NOT NULL OR expires_at IS NOT NULL)
);
CREATE UNIQUE INDEX uq_carts_guest_hash ON carts (guest_key_hash) WHERE guest_key_hash IS NOT NULL;
CREATE UNIQUE INDEX uq_carts_active_customer ON carts (customer_id) WHERE customer_id IS NOT NULL AND status = 'ACTIVE';
CREATE INDEX idx_carts_expires ON carts (expires_at) WHERE expires_at IS NOT NULL;

CREATE TABLE cart_items (
    id         UUID PRIMARY KEY,
    cart_id    UUID        NOT NULL REFERENCES carts (id) ON DELETE CASCADE,
    variant_id UUID        NOT NULL REFERENCES product_variants (id),
    quantity   INTEGER     NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_cart_items_variant UNIQUE (cart_id, variant_id),
    CONSTRAINT chk_cart_items_quantity CHECK (quantity BETWEEN 1 AND 99)
);
