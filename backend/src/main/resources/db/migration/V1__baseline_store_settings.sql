-- Faz 0 baseline. Tenant-ready yaklaşım: marka/KDV/para birimi kodda değil ayarda (ADR-0002).
CREATE TABLE store_settings (
    id              UUID PRIMARY KEY,
    store_name      VARCHAR(200) NOT NULL,
    default_currency CHAR(3)     NOT NULL DEFAULT 'TRY',
    default_locale  VARCHAR(10)  NOT NULL DEFAULT 'tr-TR',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_currency_len CHECK (char_length(default_currency) = 3)
);

-- Tek satır kuralı: bu kurulumda yalnızca bir mağaza ayarı olabilir.
CREATE UNIQUE INDEX uq_store_settings_singleton ON store_settings ((true));
