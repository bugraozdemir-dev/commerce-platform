-- Para: BIGINT minor unit (kuruş), KDV DAHİL satış fiyatı (varsayım, ADR-0009). Para birimi: VARCHAR(3).

CREATE TABLE categories (
    id         UUID PRIMARY KEY,
    parent_id  UUID REFERENCES categories (id),
    name       VARCHAR(200) NOT NULL,
    slug       VARCHAR(200) NOT NULL,
    sort_order INTEGER      NOT NULL DEFAULT 0,
    is_active  BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_categories_slug UNIQUE (slug),
    CONSTRAINT chk_categories_not_self_parent CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE INDEX idx_categories_parent ON categories (parent_id);

CREATE TABLE products (
    id          UUID PRIMARY KEY,
    name        VARCHAR(300)  NOT NULL,
    slug        VARCHAR(300)  NOT NULL,
    description VARCHAR(10000),
    brand       VARCHAR(200),
    status      VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_products_slug UNIQUE (slug),
    CONSTRAINT chk_products_status CHECK (status IN ('DRAFT','ACTIVE','ARCHIVED'))
);
CREATE INDEX idx_products_status_created ON products (status, created_at DESC);

CREATE TABLE product_categories (
    product_id  UUID NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    category_id UUID NOT NULL REFERENCES categories (id),
    PRIMARY KEY (product_id, category_id)
);
CREATE INDEX idx_product_categories_category ON product_categories (category_id);

CREATE TABLE product_variants (
    id                    UUID PRIMARY KEY,
    product_id            UUID          NOT NULL REFERENCES products (id),
    sku                   VARCHAR(64)   NOT NULL,
    name                  VARCHAR(200)  NOT NULL,
    attributes            JSONB         NOT NULL DEFAULT '{}'::jsonb,
    price_minor           BIGINT        NOT NULL,
    compare_at_price_minor BIGINT,
    currency              VARCHAR(3)    NOT NULL DEFAULT 'TRY',
    tax_rate_percent      NUMERIC(5,2)  NOT NULL,
    barcode               VARCHAR(64),
    weight_grams          INTEGER,
    status                VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_variants_sku UNIQUE (sku),
    CONSTRAINT chk_variants_price CHECK (price_minor >= 0),
    CONSTRAINT chk_variants_compare_at CHECK (compare_at_price_minor IS NULL OR compare_at_price_minor > price_minor),
    CONSTRAINT chk_variants_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_variants_tax CHECK (tax_rate_percent >= 0 AND tax_rate_percent <= 100),
    CONSTRAINT chk_variants_weight CHECK (weight_grams IS NULL OR weight_grams >= 0),
    CONSTRAINT chk_variants_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE INDEX idx_product_variants_product ON product_variants (product_id);

-- Yalnızca tablo; yükleme/object storage Faz 5'te.
CREATE TABLE product_images (
    id          UUID PRIMARY KEY,
    product_id  UUID         NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    variant_id  UUID REFERENCES product_variants (id),
    storage_key VARCHAR(500) NOT NULL,
    alt_text    VARCHAR(300),
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_product_images_product ON product_images (product_id, sort_order);

CREATE TABLE warehouses (
    id           UUID PRIMARY KEY,
    code         VARCHAR(20)  NOT NULL,
    name         VARCHAR(200) NOT NULL,
    city         VARCHAR(100),
    address_line VARCHAR(500),
    is_active    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_warehouses_code UNIQUE (code),
    CONSTRAINT chk_warehouses_code CHECK (code ~ '^[A-Z0-9_-]{2,20}$')
);

-- available = on_hand - reserved (ADR-0009). Veritabanı da bu değişmezi korur.
CREATE TABLE inventory_items (
    id           UUID PRIMARY KEY,
    variant_id   UUID        NOT NULL REFERENCES product_variants (id),
    warehouse_id UUID        NOT NULL REFERENCES warehouses (id),
    on_hand      INTEGER     NOT NULL DEFAULT 0,
    reserved     INTEGER     NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_inventory_items_variant_warehouse UNIQUE (variant_id, warehouse_id),
    CONSTRAINT chk_inventory_on_hand CHECK (on_hand >= 0),
    CONSTRAINT chk_inventory_reserved CHECK (reserved >= 0),
    CONSTRAINT chk_inventory_reserved_le_on_hand CHECK (reserved <= on_hand)
);
CREATE INDEX idx_inventory_items_warehouse ON inventory_items (warehouse_id);

-- Değiştirilemez denetim izi: uygulama yalnızca INSERT yapar.
CREATE TABLE stock_movements (
    id                UUID PRIMARY KEY,
    inventory_item_id UUID         NOT NULL REFERENCES inventory_items (id),
    movement_type     VARCHAR(30)  NOT NULL,
    quantity_delta    INTEGER      NOT NULL,
    on_hand_after     INTEGER      NOT NULL,
    reason            VARCHAR(30)  NOT NULL,
    note              VARCHAR(500),
    admin_user_id     UUID REFERENCES admin_users (id),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_stock_movements_type CHECK (movement_type IN
        ('ADJUSTMENT','RESERVATION_COMMIT','RELEASE','SALE','RETURN','TRANSFER_IN','TRANSFER_OUT')),
    CONSTRAINT chk_stock_movements_delta CHECK (quantity_delta <> 0),
    CONSTRAINT chk_stock_movements_after CHECK (on_hand_after >= 0),
    CONSTRAINT chk_stock_movements_reason CHECK (reason IN
        ('INITIAL_STOCK','RECEIVED','CORRECTION','DAMAGED','LOST','FOUND'))
);
CREATE INDEX idx_stock_movements_item ON stock_movements (inventory_item_id, created_at DESC);
