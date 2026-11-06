-- Mesafeli satış onayı: oturumda toplanır, siparişe kopyalanır (eski kayıtlar için boş olabilir).
ALTER TABLE checkout_sessions
    ADD COLUMN distance_sales_version     VARCHAR(50),
    ADD COLUMN distance_sales_accepted_at TIMESTAMPTZ,
    ADD COLUMN consent_ip                 VARCHAR(64);
ALTER TABLE orders
    ADD COLUMN distance_sales_version     VARCHAR(50),
    ADD COLUMN distance_sales_accepted_at TIMESTAMPTZ,
    ADD COLUMN consent_ip                 VARCHAR(64);

CREATE TABLE payments (
    id                 UUID PRIMARY KEY,
    order_id           UUID         NOT NULL REFERENCES orders (id),
    provider           VARCHAR(30)  NOT NULL,
    idempotency_key    VARCHAR(64)  NOT NULL,
    status             VARCHAR(30)  NOT NULL,
    amount_minor       BIGINT       NOT NULL,
    currency           VARCHAR(3)   NOT NULL,
    provider_reference VARCHAR(100),
    redirect_url       VARCHAR(1000),
    failure_code       VARCHAR(50),
    needs_review       BOOLEAN      NOT NULL DEFAULT FALSE,
    review_reason      VARCHAR(50),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at       TIMESTAMPTZ,
    CONSTRAINT uq_payments_order_key UNIQUE (order_id, idempotency_key),
    CONSTRAINT chk_payments_status CHECK (status IN ('INITIATED','PENDING','SUCCEEDED','FAILED','CANCELLED',
        'REFUND_PENDING','PARTIALLY_REFUNDED','REFUNDED')),
    CONSTRAINT chk_payments_amount CHECK (amount_minor > 0),
    CONSTRAINT chk_payments_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_payments_key CHECK (idempotency_key ~ '^[A-Za-z0-9_-]{16,64}$'),
    CONSTRAINT chk_payments_review CHECK (NOT needs_review OR review_reason IS NOT NULL)
);
-- Bir siparişte aynı anda en fazla bir açık ödeme: belirsiz ödeme varken ikinci tahsilat başlatılamaz.
CREATE UNIQUE INDEX uq_payments_active_per_order ON payments (order_id) WHERE status IN ('INITIATED','PENDING');
CREATE UNIQUE INDEX uq_payments_provider_reference ON payments (provider, provider_reference) WHERE provider_reference IS NOT NULL;
CREATE INDEX idx_payments_order ON payments (order_id, created_at DESC);
CREATE INDEX idx_payments_open ON payments (created_at) WHERE status IN ('INITIATED','PENDING');
CREATE INDEX idx_payments_review ON payments (created_at) WHERE needs_review;

-- Webhook olayları (değişmez iz). payment_id'de FK yok: bilinmeyen ödeme için gelen olaylar da kaydedilir.
CREATE TABLE payment_events (
    id                UUID PRIMARY KEY,
    provider          VARCHAR(30)  NOT NULL,
    provider_event_id VARCHAR(100) NOT NULL,
    payment_id        UUID,
    event_type        VARCHAR(30)  NOT NULL,
    outcome           VARCHAR(30)  NOT NULL DEFAULT 'RECEIVED',
    payload           TEXT         NOT NULL,
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_payment_events_provider_event UNIQUE (provider, provider_event_id)
);
CREATE INDEX idx_payment_events_payment ON payment_events (payment_id, received_at);
