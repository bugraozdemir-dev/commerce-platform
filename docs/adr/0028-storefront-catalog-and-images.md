# ADR-0028: Müşteriye açık katalog ve ürün görselleri
Durum: Kabul edildi

- `storefront` modülü salt okunur, herkese açık uçlar (`GET /api/v1/catalog/**`) sunar; SQL ile okur, yalnızca shared ve storage'a bağlıdır (catalog/inventory/pricing döngüsü yok).
- Görünürlük: ürün ACTIVE + en az bir ACTIVE varyant; kategori ve tüm ataları aktif; pasif marka gizlenir. Kategori filtresi alt kategorileri kapsar.
- Kartta fiyat = en ucuz aktif varyantın LİSTE fiyatı (kampanya yansımaz); stok yalnızca inStock/lowStock.
- Görseller (a): özel bucket'ta `product-images/<uuid>` anahtarıyla durur, backend `GET /api/v1/catalog/images/{id}` ile sunar (yalnızca yayındaki ürün; immutable önbellek, nosniff, ETag).
  Adres tek yerden üretilir (`shared.ImageUrls`). JPEG/PNG/WebP, içerikten (magic bytes) tanınır, en çok 5 MB, üründe en çok 20 görsel.
- (b) YAPILACAK (Faz 6 öncesi): görseller için herkese açık ayrı bucket + CDN. Geçiş: yükleme anahtarı/ayar ve ImageUrls değişir; arayüz değişmez.
- Bilinen: Türkçe İ/ı arama eşleşmesi; kampanya fiyatı kartta yok; sahipsiz nesne temizliği (yükleme ile kayıt arasında çökme) Faz 6.
