ALTER TABLE admin_users ADD COLUMN password_set_at TIMESTAMPTZ;
UPDATE admin_users SET password_set_at = created_at;  -- mevcut hesaplar şifresini zaten belirlemiş

CREATE TABLE admin_tokens (
    id            UUID PRIMARY KEY,
    admin_user_id UUID        NOT NULL REFERENCES admin_users (id),
    purpose       VARCHAR(20) NOT NULL,
    token_hash    VARCHAR(64) NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    consumed_at   TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_admin_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_admin_tokens_hash CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_admin_tokens_purpose CHECK (purpose IN ('INVITE','RESET'))
);
CREATE INDEX idx_admin_tokens_user ON admin_tokens (admin_user_id, created_at DESC);
