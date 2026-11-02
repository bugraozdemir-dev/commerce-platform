# ADR-0012: E-posta, transactional outbox ve hesap token'ları
Durum: Kabul edildi (Faz 2c)

## Outbox
- `outbox_events` (PostgreSQL). E-posta kaydı, iş verisini yazan işlemle aynı işlemde eklenir (`EmailOutbox.enqueue`,
  işlem dışında çağrılırsa hata verir: Propagation.MANDATORY).
- Arka plan işçisi (`@Scheduled`, 5 sn): satırları `FOR UPDATE SKIP LOCKED` ile kısa bir işlemde kilitler (2 dk),
  SMTP çağrısını işlem DIŞINDA yapar, sonucu ayrı kısa işlemle yazar. Hata: 30sn x deneme^2 geri çekilme, 8 denemede DEAD.
- Teslim garantisi en az bir kez (nadiren çift e-posta olabilir). Kayıt içeriği (token içerir) SENT/DEAD olunca silinir.
- SENT/DEAD satırlarının temizliği ve DEAD alarmı: Faz 6 (izleme).
- Genel `outbox_events` yapısı Faz 4'te ödeme/sipariş olayları için de kullanılacak (farklı event_type + işleyici).

## Hesap token'ları
- 32 bayt SecureRandom, base64url; veritabanında yalnızca SHA-256 özeti. Tek kullanımlık (atomik UPDATE), süreli.
  Aynı amaçla yeni token üretilince eskiler geçersiz olur.
- Doğrulama 24 sa, şifre sıfırlama 1 sa. Sıfırlama: saatte 3 istek sınırı; doğrulama yeniden gönderme: 2 dk bekleme.
- Şifre sıfırlanınca müşterinin tüm müşteri oturumları silinir (admin oturumları etkilenmez), kilit kalkar,
  e-posta doğrulanmış sayılır, "şifreniz değişti" bildirimi gider.
- Bağlantılar storefront'a işaret eder ve token `#` parçasındadır (sunucuya/referrer'a gitmez). Sayfalar Faz 5.

## E-posta altyapısı
- Yerelde Mailpit (SMTP 1025, arayüz http://localhost:8025). Üretim sağlayıcısı seçilmedi (SES/SendGrid/yerel);
  sağlayıcı yalnızca SMTP ayarıyla değişir. SPF/DKIM/DMARC alan adı kurulumu Faz 6.
- `management.health.mail` kapalı: SMTP kesintisi uygulamayı sağlıksız göstermemeli (outbox tekrar dener).
- DOĞRULANACAK: işlem e-postalarının hukuki sınırı ve metinleri (hukuk danışmanı).
