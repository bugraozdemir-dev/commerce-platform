CREATE TABLE customers (
    id                 UUID PRIMARY KEY,
    email              VARCHAR(254) NOT NULL,
    password_hash      VARCHAR(255) NOT NULL,
    first_name         VARCHAR(100) NOT NULL,
    last_name          VARCHAR(100) NOT NULL,
    status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_count INTEGER      NOT NULL DEFAULT 0,
    locked_until       TIMESTAMPTZ,
    last_login_at      TIMESTAMPTZ,
    email_verified_at  TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customers_email UNIQUE (email),
    CONSTRAINT chk_customers_email_lower CHECK (email = lower(email)),
    CONSTRAINT chk_customers_email_ascii CHECK (email ~ '^[!-~]+$'),
    CONSTRAINT chk_customers_status CHECK (status IN ('ACTIVE','DISABLED')),
    CONSTRAINT chk_customers_failed_nonneg CHECK (failed_login_count >= 0)
);

-- Yalnızca ekleme: izin geri alınırsa yeni satır eklenir, eski satır değiştirilmez/silinmez.
CREATE TABLE customer_consents (
    id               UUID PRIMARY KEY,
    customer_id      UUID        NOT NULL REFERENCES customers (id),
    consent_type     VARCHAR(30) NOT NULL,
    granted          BOOLEAN     NOT NULL,
    document_version VARCHAR(50),
    ip_address       VARCHAR(64),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_customer_consents_type CHECK (consent_type IN ('TERMS','MARKETING_EMAIL','MARKETING_SMS'))
);
CREATE INDEX idx_customer_consents_customer ON customer_consents (customer_id, consent_type, created_at DESC);
