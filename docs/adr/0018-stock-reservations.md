# ADR-0018: Stok rezervasyonu ve depo tahsisi (Faz 3c)
Durum: Kabul edildi

## Model
- `stock_reservations`: referans (`reference_id`: checkout oturumu/sipariş) başına, (varyant, depo) başına bir satır. Durumlar:
  ACTIVE (süreli) -> COMMITTED | RELEASED | EXPIRED; COMMITTED -> RELEASED (sevk öncesi iptal). `inventory_items.reserved`,
  ACTIVE + COMMITTED miktarların toplamıdır (ADR-0009). Satırlar silinmez (denetim izi).
- Sevkiyatta (Faz 5) COMMITTED rezervasyon tüketilir: on_hand ve reserved birlikte azalır, SALE hareketi yazılır, yeni durum eklenir.

## Tahsis
- Tüm kalemleri tek depodan karşılayabilen depo varsa o (birden çoksa depo koduna göre ilki). Yoksa kalemler bölünür: önce kullanılmış
  depolar, sonra eldeki stoğu çok olan, sonra depo kodu. Açgözlü yöntemdir; en az sevkiyat garantisi yoktur. Pasif depolar dikkate alınmaz.
- Önce ilgili `inventory_items` satırları `(variant_id, warehouse_id)` sırasıyla `FOR UPDATE` ile kilitlenir, tahsis kilitli veriyle hesaplanır,
  sonra güncellenir. Tüm yollar (ayırma, bırakma, süre dolumu) aynı sırayı ve referans başına advisory kilidi kullanır: kilitlenme yok.
- Yetersizlikte işlem geri alınır, hangi SKU'da ne kadar stok kaldığı bildirilir (409 INSUFFICIENT_STOCK).

## Yaşam döngüsü
- `reserve` idempotent (referans başına). Süre arayüzü çağırana aittir (varsayılan plan: ödeme başlatılınca 30 dk, Faz 3d).
- `commit`: yalnızca ACTIVE -> COMMITTED; süresi dolmuş/bırakılmışsa 409 RESERVATION_NOT_ACTIVE (geç ödeme senaryosu Faz 4'te ele alınır).
- `hold`: ödeme sonucu belirsizken süre dolumu işini devre dışı bırakır; commit/release bekleme işaretini temizler.
- `release`: ACTIVE/COMMITTED -> RELEASED (idempotent). Süre dolumu işi (varsayılan 60 sn) yalnızca ACTIVE, bekleme işaretsiz ve süresi dolmuşları EXPIRED yapar.
- Faz 6: bekleme süresi üst sınırı + uyarı, rezervasyon izleme metrikleri, admin rezervasyon görünümü.

## Değişmezler (testlerle korunur)
reserved = açık rezervasyon toplamı; on_hand >= reserved >= 0 (DB CHECK); aynı son ürün iki müşteriye ayrılamaz; ayrılan stok manuel düzeltmeyle düşürülemez.
