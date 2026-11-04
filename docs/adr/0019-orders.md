# ADR-0019: Sipariş oluşturma (Faz 3d)
Durum: Kabul edildi

## Akış
`POST /api/v1/checkout/sessions/{id}/confirm`, tek veritabanı işleminde: oturum satırını kilitle -> bu oturumdan sipariş varsa onu dön
(idempotent) -> teklif süresi/durumu denetle -> kalemlerin satışta olduğunu denetle -> fiyatı ve kargoyu yeniden hesapla, teklif özetiyle
karşılaştır (fark: 409 PRICE_CHANGED) -> siparişi + kalemleri + durum geçmişini yaz -> stok rezervasyonu (referans = sipariş kimliği, 30 dk)
-> oturum QUOTED -> PROCESSING -> sepetten sipariş edilen miktarı düş. Rezervasyon yetmezse tüm işlem geri alınır (sipariş yok).

## Anlık görüntü
Sipariş, kalem (ad, varyant adı, SKU, özellikler, liste/nihai birim fiyat, KDV oranı ve tutarı), kargo (yöntem, firma, ücret, KDV, teslim süresi),
adresler ve toplamların KOPYASIDIR. Sonradan ürün/fiyat/kargo/üyelik/adres değişse de sipariş değişmez. Toplam tutarlılığı veritabanında
CHECK ile korunur: total = alt toplam - indirim + kargo.

## Durum makinesi (sipariş)
PENDING_PAYMENT -> CONFIRMED | CANCELLED; CONFIRMED -> PROCESSING | CANCELLED; PROCESSING -> PARTIALLY_FULFILLED | FULFILLED | CANCELLED;
PARTIALLY_FULFILLED -> FULFILLED; FULFILLED -> COMPLETED; CANCELLED/COMPLETED terminal. Bu fazda yalnızca PENDING_PAYMENT -> CANCELLED işler;
ödeme sonrası geçişler ve iptal/iade iş akışları Faz 4-5'te. Her geçiş `order_status_history`'ye yazılır (kim: CUSTOMER/GUEST/ADMIN/SYSTEM).

## Numara
`SP-YYYY-NNNNNN`: önek ayardan (`app.orders.number-prefix`), yıl Europe/Istanbul, sayı veritabanı sayacından (yılla sıfırlanmaz;
geri alınan işlemlerde boşluk olabilir). Tahmin edilebilir: yetki her zaman sahiplik/anahtar ile verilir, numara tek başına yetmez.

## Misafir erişimi
`order_access_tokens`: 32 bayt rastgele anahtar, yalnızca SHA-256 özeti saklanır; bir siparişin birden çok anahtarı olabilir.
Anahtar sipariş e-postasındaki bağlantıda (`/siparis/{numara}#token=...`) ve onay yanıtında (bir kez) bulunur. Sorgulama/iptal:
`POST /api/v1/orders/lookup|cancel {orderNumber, token}`; eşleşmezse ya da biçim bozuksa hep 404. Hız sınırı Faz 6.
Misafirin sonradan hesap açıp siparişlerini hesabına bağlaması bu fazda YOK.

## İptal ve zaman aşımı
- Müşteri/misafir yalnızca PENDING_PAYMENT ve ödemesi başlamamış siparişi iptal eder; stok serbest kalır; tekrar iptal idempotenttir.
- Zaman aşımı işi (60 sn): PENDING_PAYMENT, ödemesi başlamamış ve `reservation_expires_at` geçmiş siparişleri sistem olarak iptal eder
  (neden PAYMENT_TIMEOUT), rezervasyonu bırakır, e-posta yollar. Ödemesi başlamış sipariş iptal EDİLMEZ (Faz 4 uzlaşması).
- Bilinen boşluk: sipariş iptal edilince checkout oturumu PROCESSING'de kalır; Faz 4'te oturum FAILED/EXPIRED'a çekilecek.

## Ertelenenler
`idempotency_records` (Faz 4, ödeme başlatma); admin sipariş ekranları (3f); iade/kısmi iade (Faz 4); misafir->hesap bağlama; sipariş notu/hediye paketi.
