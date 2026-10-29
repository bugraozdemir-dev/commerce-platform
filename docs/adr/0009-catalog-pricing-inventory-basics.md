# ADR-0009: Catalog, fiyat ve stok temelleri
Durum: Kabul edildi (Faz 1b). **Vergi varsayımı muhasebeci/mali müşavirle doğrulanmalı.**

## Fiyat ve vergi
- Para: `BIGINT` minor unit (kuruş) + `currency VARCHAR(3)` (şimdilik TRY). Float yok.
- **Varsayım:** `price_minor` **KDV dahil** son tüketici fiyatıdır (Türkiye B2C normu). KDV tutarı ve matrah checkout/sipariş
  anında `tax_rate_percent`'ten hesaplanıp sipariş kalemine snapshot olarak yazılır (Faz 3). Hesaplama kuralları (yuvarlama,
  indirim dağıtımı, kargo KDV'si) Faz 3'te ayrı ADR'de netleşecek.
- `compare_at_price_minor` (üstü çizili fiyat) satış fiyatından büyük olmalı (DB CHECK + API).

## Catalog
- Ürün = vitrin kaydı; **satılabilir birim varyanttır (SKU)**. Her ürünün en az bir varyantı olur.
- SKU global benzersiz ve **değişmez** (sipariş snapshot'ları referans verir). Slug'lar benzersiz.
- Ürün DRAFT oluşur; ACTIVE için en az bir aktif varyant gerekir. Silme yok, ARCHIVED kullanılır.
- Varyant seçenekleri (`attributes` JSONB: renk/beden vb.). Görseller için tablo var, yükleme Faz 5 (object storage).

## Stok
- `available = on_hand - reserved`. `reserved` aktif rezervasyonların toplamıdır (Faz 3'te dolacak). İade edilen ürün
  otomatik `on_hand`'e eklenmez; ayrı onaylı hareketle girer.
- Her (varyant, depo) çifti tek `inventory_items` satırı. Değişmezler DB'de: `on_hand >= 0`, `reserved >= 0`, `reserved <= on_hand`.
- Düzeltme tek atomik koşullu `UPDATE ... WHERE on_hand + delta >= reserved` ile yapılır; yarış durumunda satır kilidi sıralar.
  Eşzamanlılık testi gerçek PostgreSQL'de çalışır. Aynı mekanizma Faz 3 rezervasyonunda kullanılacak.
- Her değişiklik `stock_movements`'a (değişmez iz) ve `admin_audit_log`'a yazılır.
- Modül sınırı: inventory, catalog'a yalnızca `VariantLookup` üzerinden erişir. Veritabanında FK vardır (bütünlük için bilinçli).

## Yetki
`OWNER` ve `CATALOG_MANAGER` catalog/depo/stok uçlarını kullanabilir; `ORDER_MANAGER` ve `SUPPORT` kullanamaz (403).
