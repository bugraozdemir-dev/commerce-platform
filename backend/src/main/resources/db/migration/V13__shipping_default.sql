ALTER TABLE shipping_methods ADD COLUMN is_default BOOLEAN NOT NULL DEFAULT FALSE;

-- En fazla bir varsayılan yöntem; varsayılan yöntem aktif olmak zorunda.
CREATE UNIQUE INDEX uq_shipping_methods_default ON shipping_methods ((true)) WHERE is_default;
ALTER TABLE shipping_methods ADD CONSTRAINT chk_shipping_default_active CHECK (NOT is_default OR is_active);
