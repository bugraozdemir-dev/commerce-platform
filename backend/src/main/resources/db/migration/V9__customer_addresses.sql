CREATE TABLE customer_addresses (
    id             UUID PRIMARY KEY,
    customer_id    UUID         NOT NULL REFERENCES customers (id),
    label          VARCHAR(50)  NOT NULL,
    recipient_name VARCHAR(200) NOT NULL,
    phone          VARCHAR(16)  NOT NULL,
    province       VARCHAR(100) NOT NULL,
    district       VARCHAR(100) NOT NULL,
    neighborhood   VARCHAR(150),
    address_line   VARCHAR(500) NOT NULL,
    postal_code    VARCHAR(5),
    is_default     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_customer_addresses_phone CHECK (phone ~ '^\+905[0-9]{9}$'),
    CONSTRAINT chk_customer_addresses_postal CHECK (postal_code IS NULL OR postal_code ~ '^[0-9]{5}$')
);
CREATE INDEX idx_customer_addresses_customer ON customer_addresses (customer_id);

-- Bir müşterinin en fazla bir varsayılan adresi olabilir (uygulama hatası olsa bile veritabanı korur).
CREATE UNIQUE INDEX uq_customer_addresses_default ON customer_addresses (customer_id) WHERE is_default;
