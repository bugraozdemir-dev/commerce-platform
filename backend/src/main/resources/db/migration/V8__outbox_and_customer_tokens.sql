CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY,
    event_type      VARCHAR(50)  NOT NULL,
    payload         JSONB        NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_until    TIMESTAMPTZ,
    last_error      VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at    TIMESTAMPTZ,
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING','SENT','DEAD')),
    CONSTRAINT chk_outbox_attempts CHECK (attempts >= 0)
);
CREATE INDEX idx_outbox_pending ON outbox_events (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE customer_tokens (
    id          UUID PRIMARY KEY,
    customer_id UUID         NOT NULL REFERENCES customers (id),
    purpose     VARCHAR(30)  NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customer_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_customer_tokens_hash CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_customer_tokens_purpose CHECK (purpose IN ('EMAIL_VERIFY','PASSWORD_RESET'))
);
CREATE INDEX idx_customer_tokens_customer ON customer_tokens (customer_id, purpose, created_at DESC);
