# ADR-0022: İadeler ve uzlaştırma (Faz 4b)
Durum: Kabul edildi

## İade modeli
- `refunds` (INITIATED -> PENDING -> SUCCEEDED | FAILED) ve `refund_items`. Bir ödemede aynı anda en fazla bir açık (INITIATED/PENDING) iade: kısmi benzersiz indeks.
- `payments.refunded_minor` (tamamlanan) ve `refund_pending_minor` (açık); CHECK: ikisinin toplamı ödeme tutarını aşamaz. Ayırma atomik koşullu UPDATE'tir.
  Ödeme durumu iade durumundan hesaplanır: bekleyen varsa REFUND_PENDING, tamamı iade edildiyse REFUNDED, bir kısmıysa PARTIALLY_REFUNDED, yoksa SUCCEEDED.
- Kalem iadesi, siparişin anlık görüntüsünden (indirim dağıtımı dahil) KÜMÜLATİF hesaplanır: floor(kalemToplamı * toplamİadeAdedi / adet) farkı. Parçalı iadeler toplamda
  tam kalem tutarına eşittir. Kargo yalnızca bir kez, tam tutarıyla iade edilir. İki tür iade: ITEMS (kalem + isteğe bağlı kargo) ve REMAINDER (incelemedeki ödemenin kalanı).
- Akış ödeme başlatmayla aynıdır: Tx1 (kilit, kurallar, ayırma, INITIATED kaydı) -> sağlayıcı (işlem DIŞI; sağlayıcıya idempotency anahtarı olarak iade kimliğimiz gider) -> Tx2 (PENDING/SUCCEEDED/FAILED).
  Zaman aşımında INITIATED kalır; aynı Idempotency-Key ile devam edilir; yeni anahtarla ikinci iade 409 REFUND_IN_PROGRESS.
- Kilit sırası: önce ödeme satırı, sonra sipariş/iade satırı (webhook, uzlaştırma ve admin akışlarında aynı); kilitlenme olmaz.
- İade stoğa OTOMATİK girmez. `POST /api/v1/admin/refunds/{id}/restock`: yalnızca SUCCEEDED iade; kalem başına iade edilen adedi aşmaz; seçilen depoya RETURNED hareketi.
- Ödenmiş siparişin iptali (yalnızca CONFIRMED): sipariş CANCELLED, rezervasyon serbest (mal depodan çıkmadı), kalan tutarın tamamı iade. Kargolama (Faz 5) bu uca kargolanmış siparişleri reddettirecek.

## İnceleme (needs_review)
Neden kodları: LATE_SUCCESS, DUPLICATE_PAYMENT, PAID_CANCELLED_ORDER, PAID_ORDER_NOT_CONFIRMABLE, AMOUNT_MISMATCH, CONFLICTING_FAILURE, REFUND_AMOUNT_MISMATCH,
REFUND_STATE_CONFLICT, STALE_PENDING, UNKNOWN_AT_PROVIDER. Para hareketi OTOMATİK yapılmaz: admin kuyruğu (`GET /api/v1/admin/payments/review`) -> mükerrer/iptal ödemelerde
"kalan tutarı iade et", diğerlerinde notla "çözüldü". Her işlem audit loguna yazılır.

## Uzlaştırma
Her dakika: 10 dakikadan eski INITIATED/PENDING ödemeler ve iadeler sağlayıcıya sorulur (sağlayıcı çağrısı işlem DIŞINDA; sonuç, satır kilitlenip durum hâlâ aynıysa uygulanır).
Başarılı -> webhook ile aynı yol; başarısız/iptal -> aynı yol; sağlayıcıda kayıt yok (INITIATED) -> FAILED NOT_FOUND_AT_PROVIDER; 24 sa PENDING -> STALE_PENDING.
Sağlayıcıya ulaşılamazsa atlanır, sonraki tur dener. Üretimde izleme/alarm Faz 6.

## Sonraya
Checkout oturumu COMPLETED/FAILED geçişleri; serbest tutarlı iade; kısmi sevkiyat sonrası iade/iptal kuralları (Faz 5); admin ekranları (3f); gerçek sağlayıcı iade adaptörü.
DOĞRULANACAK (mali müşavir): iade faturası/iade belgesi (e-fatura, gider pusulası/iade faturası), KDV düzeltmesi, kargo ücretinin iadesi.
