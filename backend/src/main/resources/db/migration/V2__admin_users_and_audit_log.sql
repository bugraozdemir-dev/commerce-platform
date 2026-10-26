CREATE TABLE admin_users (
    id                 UUID PRIMARY KEY,
    email              VARCHAR(254) NOT NULL,
    password_hash      VARCHAR(255) NOT NULL,
    role               VARCHAR(30)  NOT NULL,
    status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_count INTEGER      NOT NULL DEFAULT 0,
    locked_until       TIMESTAMPTZ,
    last_login_at      TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_admin_users_email UNIQUE (email),
    CONSTRAINT chk_admin_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT chk_admin_users_role CHECK (role IN ('OWNER','CATALOG_MANAGER','ORDER_MANAGER','SUPPORT')),
    CONSTRAINT chk_admin_users_status CHECK (status IN ('ACTIVE','DISABLED')),
    CONSTRAINT chk_admin_users_failed_nonneg CHECK (failed_login_count >= 0)
);

CREATE TABLE admin_audit_log (
    id            UUID PRIMARY KEY,
    admin_user_id UUID REFERENCES admin_users (id),
    action        VARCHAR(100) NOT NULL,
    resource_type VARCHAR(100),
    resource_id   VARCHAR(100),
    details       JSONB        NOT NULL DEFAULT '{}'::jsonb,
    ip_address    VARCHAR(64),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_admin_audit_log_created ON admin_audit_log (created_at DESC);
CREATE INDEX idx_admin_audit_log_user ON admin_audit_log (admin_user_id, created_at DESC);
