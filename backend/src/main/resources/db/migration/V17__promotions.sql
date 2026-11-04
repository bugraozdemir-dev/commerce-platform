CREATE TABLE promotions (
    id                       UUID PRIMARY KEY,
    name                     VARCHAR(200)  NOT NULL,
    description              VARCHAR(1000),
    coupon_code              VARCHAR(30),
    is_active                BOOLEAN       NOT NULL DEFAULT TRUE,
    starts_at                TIMESTAMPTZ,
    ends_at                  TIMESTAMPTZ,
    priority                 INTEGER       NOT NULL DEFAULT 0,
    stackable                BOOLEAN       NOT NULL DEFAULT FALSE,
    effect_type              VARCHAR(10)   NOT NULL,
    percent_bps              INTEGER,
    amount_minor             BIGINT,
    max_discount_minor       BIGINT,
    min_subtotal_minor       BIGINT,
    usage_limit_total        INTEGER,
    usage_limit_per_customer INTEGER,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    -- NULL'a karşı açık kontroller: CHECK, NULL sonucunda GEÇER; bu yüzden IS NOT NULL'lar şart.
    CONSTRAINT chk_promotions_effect CHECK (
        (effect_type = 'PERCENT' AND percent_bps IS NOT NULL AND percent_bps BETWEEN 1 AND 10000 AND amount_minor IS NULL)
        OR (effect_type = 'AMOUNT' AND amount_minor IS NOT NULL AND amount_minor > 0 AND percent_bps IS NULL)),
    CONSTRAINT chk_promotions_window CHECK (starts_at IS NULL OR ends_at IS NULL OR ends_at > starts_at),
    CONSTRAINT chk_promotions_coupon CHECK (coupon_code IS NULL OR coupon_code ~ '^[A-Z0-9_-]{3,30}$'),
    CONSTRAINT chk_promotions_priority CHECK (priority BETWEEN 0 AND 1000),
    CONSTRAINT chk_promotions_limits CHECK ((usage_limit_total IS NULL OR usage_limit_total >= 1)
        AND (usage_limit_per_customer IS NULL OR usage_limit_per_customer >= 1)),
    CONSTRAINT chk_promotions_caps CHECK ((max_discount_minor IS NULL OR max_discount_minor > 0)
        AND (min_subtotal_minor IS NULL OR min_subtotal_minor >= 0))
);
CREATE UNIQUE INDEX uq_promotions_coupon ON promotions (coupon_code) WHERE coupon_code IS NOT NULL;
CREATE INDEX idx_promotions_auto ON promotions (is_active) WHERE coupon_code IS NULL;

CREATE TABLE promotion_groups (
    promotion_id UUID NOT NULL REFERENCES promotions (id) ON DELETE CASCADE,
    group_id     UUID NOT NULL REFERENCES customer_groups (id),
    PRIMARY KEY (promotion_id, group_id)
);

-- target_id çok biçimli (marka/kategori/ürün/varyant) olduğu için FK yok; varlık servis katmanında doğrulanır.
CREATE TABLE promotion_targets (
    promotion_id UUID        NOT NULL REFERENCES promotions (id) ON DELETE CASCADE,
    target_type  VARCHAR(10) NOT NULL,
    target_id    UUID        NOT NULL,
    PRIMARY KEY (promotion_id, target_type, target_id),
    CONSTRAINT chk_promotion_targets_type CHECK (target_type IN ('BRAND','CATEGORY','PRODUCT','VARIANT'))
);

CREATE TABLE promotion_redemptions (
    id           UUID PRIMARY KEY,
    promotion_id UUID        NOT NULL REFERENCES promotions (id),
    order_id     UUID        NOT NULL REFERENCES orders (id),
    customer_id  UUID REFERENCES customers (id),
    discount_minor BIGINT    NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_promotion_redemptions_order UNIQUE (promotion_id, order_id),
    CONSTRAINT chk_promotion_redemptions_amount CHECK (discount_minor > 0)
);
CREATE INDEX idx_promotion_redemptions_customer ON promotion_redemptions (promotion_id, customer_id) WHERE customer_id IS NOT NULL;
CREATE INDEX idx_promotion_redemptions_order ON promotion_redemptions (order_id);

-- Oturum, kullanılan kupon kodunu saklar (onayda yeniden hesap için).
ALTER TABLE checkout_sessions ADD COLUMN coupon_code VARCHAR(30);
ALTER TABLE checkout_sessions ADD CONSTRAINT chk_checkout_coupon CHECK (coupon_code IS NULL OR coupon_code ~ '^[A-Z0-9_-]{3,30}$');

-- Sipariş kalemi: unit_price_minor indirim ÖNCESİ birim fiyat; line_total = unit * adet - indirim.
ALTER TABLE order_items ADD COLUMN discount_minor BIGINT NOT NULL DEFAULT 0;
ALTER TABLE order_items DROP CONSTRAINT chk_order_items_total;
ALTER TABLE order_items ADD CONSTRAINT chk_order_items_total CHECK (line_total_minor = unit_price_minor * quantity - discount_minor);
ALTER TABLE order_items ADD CONSTRAINT chk_order_items_discount CHECK (discount_minor >= 0 AND discount_minor <= unit_price_minor * quantity);

-- Kampanya bazlı döküm (snapshot): promotion_id'de FK yok, kampanya değişse/pasifleşse de sipariş kaydı durur.
CREATE TABLE order_discounts (
    id             UUID PRIMARY KEY,
    order_id       UUID         NOT NULL REFERENCES orders (id),
    seq            INTEGER      NOT NULL,
    promotion_id   UUID         NOT NULL,
    promotion_name VARCHAR(200) NOT NULL,
    coupon_code    VARCHAR(30),
    discount_minor BIGINT       NOT NULL,
    CONSTRAINT uq_order_discounts_seq UNIQUE (order_id, seq),
    CONSTRAINT chk_order_discounts_amount CHECK (discount_minor > 0)
);
