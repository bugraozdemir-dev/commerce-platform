# ADR-0030: Üretim yapılandırma denetimi
Durum: Kabul edildi

- SECURE_COOKIES=true (üretim benzeri ortam) ile başlayan uygulama, güvensiz/varsayılan yapılandırma bulursa AÇILMAYI REDDEDER; tüm sorunları tek seferde listeler (değer yazmaz).
- Hata kimlikleri PRODUCTION_CHECK_IGNORE (virgüllü) ile bilinçli olarak uyarıya düşürülebilir (staging). Uyarılar günlüğe yazılır.
- Denetlenenler: hız sınırı ve vekil adres güveni, veritabanı ve depolama kimlik bilgileri, sandbox gizli anahtarları (sandbox açıksa), herkese açık adreslerin https ve yerel olmaması, e-posta sunucusu ve gönderen,
  taslak hukuk sürümleri, API dokümantasyonunun kapalılığı. Uyarı: bootstrap parolası, depolama kovasını otomatik oluşturma, varsayılan mağaza adı.
- Sandbox ödeme/kargo sağlayıcısı + SECURE_COOKIES=true birlikteliği ayrıca PaymentProviders/ShippingProviders tarafından reddedilir (APP_PAYMENTS_ALLOW_SANDBOX_WITH_SECURE_COOKIES=true ile bilinçli geçilir; yalnızca deneme ortamı).
