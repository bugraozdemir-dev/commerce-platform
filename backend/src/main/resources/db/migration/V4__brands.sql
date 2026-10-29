-- Marka: serbest metin yerine yönetilen kayıt (ADR-0010 öncesi katalog temizliği).
CREATE TABLE brands (
    id              UUID PRIMARY KEY,
    name            VARCHAR(200) NOT NULL,
    slug            VARCHAR(200) NOT NULL,
    normalized_name VARCHAR(200) NOT NULL,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_brands_slug UNIQUE (slug),
    CONSTRAINT uq_brands_normalized_name UNIQUE (normalized_name),
    CONSTRAINT chk_brands_normalized CHECK (normalized_name ~ '^[a-z0-9]+$'),
    CONSTRAINT chk_brands_slug CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

-- Mevcut serbest metin markaları normalize edip tekilleştir (aynı anahtardakiler tek marka olur,
-- görünen ad olarak en sık kullanılan yazım seçilir).
WITH raw AS (
    SELECT trim(brand) AS name,
           regexp_replace(lower(translate(trim(brand), 'İIıÇçĞğÖöŞşÜü', 'iiiccggoossuu')), '[^a-z0-9]', '', 'g') AS key
      FROM products
     WHERE brand IS NOT NULL AND trim(brand) <> ''
), ranked AS (
    SELECT key, name, count(*) AS c FROM raw WHERE key <> '' GROUP BY key, name
), picked AS (
    SELECT DISTINCT ON (key) key, name FROM ranked ORDER BY key, c DESC, name
)
INSERT INTO brands (id, name, slug, normalized_name)
SELECT gen_random_uuid(), name,
       trim(both '-' from regexp_replace(lower(translate(name, 'İIıÇçĞğÖöŞşÜü', 'iiiccggoossuu')), '[^a-z0-9]+', '-', 'g')),
       key
  FROM picked;

-- Ürünleri yeni markalara bağla, sonra eski metin sütununu kaldır.
ALTER TABLE products ADD COLUMN brand_id UUID REFERENCES brands (id);

UPDATE products p
   SET brand_id = b.id
  FROM brands b
 WHERE p.brand IS NOT NULL
   AND b.normalized_name =
       regexp_replace(lower(translate(trim(p.brand), 'İIıÇçĞğÖöŞşÜü', 'iiiccggoossuu')), '[^a-z0-9]', '', 'g');

ALTER TABLE products DROP COLUMN brand;
CREATE INDEX idx_products_brand ON products (brand_id);
