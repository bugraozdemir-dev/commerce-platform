# ADR-0021: Ödemeler ve mesafeli satış onayı (Faz 4a)
Durum: Kabul edildi

## Sağlayıcı
Sağlayıcıdan bağımsız adaptör (`PaymentProvider`: create, status, verifyAndParse; iade 4b). Faz 4a'da yalnızca sandbox. Gerçek sağlayıcı seçim kriterleri:
BDDK/TCMB lisanslı ödeme kuruluşu; hosted checkout ve 3D Secure; imzalı webhook ve olay kimliği; oluşturma çağrısında idempotency;
durum sorgulama API'si; iade ve kısmi iade API'si; sandbox ortamı; taksit desteği; komisyon, vade ve hesaba geçiş süresi;
PCI kapsamının dar kalması (kart verisi bizde saklanmaz); dokümantasyon ve destek kalitesi. Gerçek sağlayıcının API'si doğrulanmadan adaptör yazılmaz.

## Akış
1) Başlatma (Tx1): kilit + idempotency + kurallar -> payment INITIATED, order.payment_started_at, rezervasyon hold. 2) Sağlayıcı çağrısı (işlem DIŞI;
   sağlayıcıya idempotency anahtarı olarak ödeme kimliğimiz gider). 3) Sonuç (Tx2): PENDING (+yönlendirme adresi) | FAILED. Timeout: INITIATED kalır, tekrar
   deneme aynı anahtarla; yeni anahtarla ikinci ödeme 409 PAYMENT_IN_PROGRESS (belirsiz ödeme uzlaşılmadan ikinci tahsilat yok).
   Bir siparişte aynı anda en fazla bir açık (INITIATED/PENDING) ödeme (kısmi benzersiz indeks). En çok 5 deneme. Yeni deneme yalnızca rezervasyon süresi içinde.

## Webhook
`POST /api/v1/payments/webhooks/{provider}`: CSRF dışı, imza zorunlu (401), biçim bozuksa 400. `payment_events (provider, provider_event_id)` benzersiz: tekrar -> DUPLICATE (200,
tekrar işlenmez). Olay + işleme TEK işlemde: işleme hata verirse olay geri alınır, sağlayıcı yeniden dener. Ödeme, sağlayıcıya verdiğimiz `paymentId` ile bulunur
(yanıt kaybolsa da). Tutar/para birimi uyuşmazlığı uygulanmaz, needs_review.

## Durum makinesi (ödeme)
INITIATED -> PENDING | SUCCEEDED | FAILED | CANCELLED; PENDING -> SUCCEEDED | FAILED | CANCELLED; FAILED/CANCELLED -> SUCCEEDED (geç gelen sağlayıcı sonucu,
needs_review LATE_SUCCESS); SUCCEEDED -> REFUND_PENDING; REFUND_PENDING -> PARTIALLY_REFUNDED | REFUNDED | SUCCEEDED; PARTIALLY_REFUNDED -> REFUND_PENDING | REFUNDED.
AUTHORIZED yok (anında tahsilat). İade geçişleri 4b'de.

## Başarılı ödemenin sipariş etkisi (`OrderPayments.confirmPaid`)
PENDING_PAYMENT -> CONFIRMED + rezervasyon COMMITTED + e-posta. Sipariş zaten onaylıysa (mükerrer ödeme), iptalse, ya da rezervasyon kaybolmuşsa: ödeme SUCCEEDED
kalır, needs_review (DUPLICATE_PAYMENT, PAID_CANCELLED_ORDER, PAID_ORDER_NOT_CONFIRMABLE) ve 4b iade akışı devralır. Başarısızlıkta: hold kalkar,
payment_started_at temizlenir, sipariş PENDING_PAYMENT'ta kalır ve süre dolunca normal iptal edilir.

## Mesafeli satış onayı
Oturum oluştururken `distanceSalesAccepted=true` ve güncel `distanceSalesVersion` (app.legal.distance-sales-version) zorunlu; aksi 400 DISTANCE_SALES_NOT_ACCEPTED /
409 TERMS_VERSION_MISMATCH. Sürüm + zaman + IP oturuma, siparişe kopyalanır. `GET /api/v1/checkout/terms` güncel sürümü verir.
DOĞRULANACAK (hukuk danışmanı): Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi metinleri, ödeme yükümlülüğü bildirimi ve onay biçimi, metin arşivi.

## Sonraya (4b ve ötesi)
Uzlaştırma işi; iade/kısmi iade; ödenmiş-iptal otomatik iadesi; needs_review admin görünümü; 3D Secure/ACTION_REQUIRED; checkout oturumunun COMPLETED/FAILED
geçişleri (şimdilik PROCESSING'de kalır); toplamı 0 olan siparişlerin ödemesiz onayı; üretim sağlayıcısı adaptörü.
