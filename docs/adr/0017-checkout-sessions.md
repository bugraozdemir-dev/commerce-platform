# ADR-0017: Checkout oturumu, teklif ve vergi hesabı (Faz 3b)
Durum: Kabul edildi

## Oturum
- `checkout_sessions`: sahibi müşteri ya da misafir (`guest_key_hash`, CART_KEY çerezinin SHA-256 özeti). Başkasının oturumu 404.
- Oturum sepetten BAĞIMSIZDIR: teklif anındaki kalemler, fiyatlar, KDV, kargo ve adresler JSON olarak saklanır.
  Sipariş onayında (3d) fiyat yeniden hesaplanıp `quote_hash` ile karşılaştırılır; fark varsa 409 (PRICE_CHANGED) ve yeni teklif.
- Sahip başına en fazla bir `QUOTED` oturum (kısmi benzersiz indeks). Yeni oturum eskisini EXPIRED yapar; eşzamanlı istekler
  `pg_advisory_xact_lock(owner)` ile sıralanır. Teklif ömrü 15 dk (`app.checkout.quote-ttl-minutes`); süre dolumu okuma anında işlenir.
- Misafir: e-posta + teslimat adresi checkout'ta girilir (e-posta ASCII, kayıttaki kural). Müşteri: kayıtlı adres (`savedAddressId`) ya da
  satır içi adres; ikisi birden ya da hiçbiri geçersiz. Fatura adresi verilmezse teslimat adresiyle aynıdır.
  Fatura bilgisi (TCKN/vergi no) yok: e-fatura fazında (ADR-0013).
- Bilinen sınır: oturum PROCESSING'e geçince QUOTED benzersizliği serbest kalır; 3d'de onay sırasında sahibin aktif işlemi ayrıca denetlenecek.

## Durum makinesi
QUOTED -> PROCESSING | EXPIRED
PROCESSING -> ACTION_REQUIRED | COMPLETED | FAILED
ACTION_REQUIRED -> PROCESSING | COMPLETED | FAILED | EXPIRED
COMPLETED, FAILED, EXPIRED: terminal (başarısız işlem yeni oturumla tekrar denenir).
DRAFT yok: oturum teklifle birlikte doğar.

## Vergi hesabı (KDV dahil fiyat)
Satır bazında: net = HALF_UP(brüt * 100 / (100 + oran)); KDV = brüt - net. Kargo ücreti için aynı. Toplam KDV, satır/kargo KDV'lerinin toplamıdır
(oran bazında dökümle). Kuruş cinsinden tam sayı hesabı; ondalık sayı (float) yok.
DOĞRULANACAK (mali müşavir): yuvarlama yönteminin e-fatura ile uyumu, kargo KDV oranı, indirimin satırlara dağıtımı (3e).

## Teklif bileşenleri
Ara toplam (liste fiyatı; kampanya motoru 3e'de), indirim (şimdilik 0), kargo (eşik, indirimli ara toplam üzerinden), toplam, KDV dökümü.
Fiyat teklifinin tek sahibi `pricing`, kargo ücretinin tek sahibi `fulfillment`; checkout yalnızca birleştirir.
