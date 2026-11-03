CREATE TABLE checkout_sessions (
    id                   UUID PRIMARY KEY,
    customer_id          UUID REFERENCES customers (id),
    guest_key_hash       VARCHAR(64),
    status               VARCHAR(20)  NOT NULL,
    contact_email        VARCHAR(254) NOT NULL,
    shipping_address     JSONB        NOT NULL,
    billing_address      JSONB        NOT NULL,
    shipping_method_code VARCHAR(30)  NOT NULL,
    quote                JSONB        NOT NULL,
    quote_hash           VARCHAR(64)  NOT NULL,
    total_minor          BIGINT       NOT NULL,
    currency             VARCHAR(3)   NOT NULL,
    expires_at           TIMESTAMPTZ  NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_checkout_owner CHECK ((customer_id IS NOT NULL) <> (guest_key_hash IS NOT NULL)),
    CONSTRAINT chk_checkout_status CHECK (status IN ('QUOTED','PROCESSING','ACTION_REQUIRED','COMPLETED','FAILED','EXPIRED')),
    CONSTRAINT chk_checkout_hashes CHECK (quote_hash ~ '^[0-9a-f]{64}$' AND (guest_key_hash IS NULL OR guest_key_hash ~ '^[0-9a-f]{64}$')),
    CONSTRAINT chk_checkout_total CHECK (total_minor >= 0),
    CONSTRAINT chk_checkout_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_checkout_email_lower CHECK (contact_email = lower(contact_email))
);

-- Sahip başına en fazla bir teklifli (QUOTED) oturum.
CREATE UNIQUE INDEX uq_checkout_quoted_customer ON checkout_sessions (customer_id)
    WHERE customer_id IS NOT NULL AND status = 'QUOTED';
CREATE UNIQUE INDEX uq_checkout_quoted_guest ON checkout_sessions (guest_key_hash)
    WHERE guest_key_hash IS NOT NULL AND status = 'QUOTED';
CREATE INDEX idx_checkout_expiry ON checkout_sessions (expires_at) WHERE status = 'QUOTED';
