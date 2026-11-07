# ADR-0023: Admin operasyon ekranları (Faz 3f)
Durum: Kabul edildi

- Yetki matrisi: sipariş okuma OWNER/ORDER_MANAGER/SUPPORT; ödeme, iade, iptal-iade, stoğa alma, inceleme OWNER/ORDER_MANAGER; kargo yöntemleri OWNER/ORDER_MANAGER;
  depo listesi OWNER/CATALOG_MANAGER/ORDER_MANAGER (iade stoğa alma için). Menü yalnızca kolaylıktır, asıl denetim sunucudadır.
- Sipariş detayı üç ayrı istekle birleşir (sipariş, ödemeler, iadeler): orders -> payments bağımlılığı oluşmaz.
- İade/iptal pencereleri her açılışta yeni Idempotency-Key üretir; INITIATED (yanıt alınamadı) sonrası form kilitlenir ve aynı anahtarla devam eder;
  sağlayıcı reddederse yeni anahtar üretilir. Stoğa alma idempotent değildir (sunucuda adet üst sınırı vardır), düğme işlem sürerken devre dışıdır.
- Sipariş görüntüleme denetim kaydına yazılmaz (kişisel veri görüntüleniyor; KVKK erişim kaydı gereksinimi hukuk danışmanıyla doğrulanacak).
