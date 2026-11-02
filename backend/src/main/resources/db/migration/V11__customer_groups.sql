CREATE TABLE customer_groups (
    id            UUID PRIMARY KEY,
    code          VARCHAR(30)  NOT NULL,
    name          VARCHAR(100) NOT NULL,
    description   VARCHAR(500),
    validity_days INTEGER      NOT NULL DEFAULT 365,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customer_groups_code UNIQUE (code),
    CONSTRAINT chk_customer_groups_code CHECK (code ~ '^[A-Z0-9_]{2,30}$'),
    CONSTRAINT chk_customer_groups_validity CHECK (validity_days BETWEEN 1 AND 3650)
);

CREATE TABLE customer_group_memberships (
    id                    UUID PRIMARY KEY,
    customer_id           UUID         NOT NULL REFERENCES customers (id),
    group_id              UUID         NOT NULL REFERENCES customer_groups (id),
    status                VARCHAR(20)  NOT NULL,
    document_key          VARCHAR(200),
    document_content_type VARCHAR(50),
    document_size         INTEGER,
    document_deleted_at   TIMESTAMPTZ,
    rejection_reason      VARCHAR(500),
    valid_until           TIMESTAMPTZ,
    decided_by            UUID REFERENCES admin_users (id),
    decided_at            TIMESTAMPTZ,
    applied_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_memberships_status CHECK (status IN ('PENDING','APPROVED','REJECTED','REVOKED','EXPIRED','WITHDRAWN')),
    CONSTRAINT chk_memberships_approved_validity CHECK (status <> 'APPROVED' OR valid_until IS NOT NULL)
);
-- Bir müşterinin bir grupta en fazla bir açık (PENDING/APPROVED) üyeliği olabilir.
CREATE UNIQUE INDEX uq_memberships_open ON customer_group_memberships (customer_id, group_id)
    WHERE status IN ('PENDING','APPROVED');
CREATE INDEX idx_memberships_customer ON customer_group_memberships (customer_id);
CREATE INDEX idx_memberships_status ON customer_group_memberships (status, applied_at DESC);

-- Varsayılan grup. Admin ad/süreyi değiştirebilir; yeni müşteri firması kurulumunda da hazır gelir.
INSERT INTO customer_groups (id, code, name, description, validity_days)
VALUES (gen_random_uuid(), 'STUDENT', 'Öğrenci', 'Öğrenci belgesiyle doğrulanan üyelik', 365);
