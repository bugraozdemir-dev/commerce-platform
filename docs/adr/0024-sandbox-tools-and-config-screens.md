# ADR-0024: Sandbox araçları ve yapılandırma ekranları (Faz 3f-2)
Durum: Kabul edildi

- Sandbox araçları (`/api/v1/admin/sandbox/**`) yalnızca `app.payments.provider=sandbox` iken oluşur (ConditionalOnProperty) ve yalnızca OWNER kullanır.
  Gerçek sağlayıcıda uçlar yoktur. Sandbox, SECURE_COOKIES=true ile zaten açılmaz (PaymentProviders).
- Olaylar gerçek webhook yolundan geçer: sunucu geçerli imzalı teslimat üretir ve PaymentWebhookService.receive'e verir (imza, tutar, tekrar, inceleme kuralları aynen işler).
  Aynı olay kimliğiyle tekrar gönderme "DUPLICATE" davranışını sınar; tutar geçersiz kılma "AMOUNT_MISMATCH" davranışını sınar.
- Zaman makinesi işlemleri (ödeme/iade yaşlandırma, ödeme penceresini kapatma) doğrudan SQL'dir ve yalnızca sandbox'ta vardır. Modül sınırları Java bağımlılıkları üzerinden
  denetlenir; bu geliştirme aracı bilerek SQL ile orders ve stock_reservations tablolarına dokunur.
- Kampanya hedefleri yanıtta görünen adla döner (CatalogRefs.names). Müşteri grubu listesi CATALOG_MANAGER'a da açıktır (kampanya hedef kitle seçimi); oluşturma/güncelleme OWNER'dadır.
- Kargo yöntemi ve kampanya ekranları, sunucu doğrulamasını aynalar; asıl denetim sunucudadır.
