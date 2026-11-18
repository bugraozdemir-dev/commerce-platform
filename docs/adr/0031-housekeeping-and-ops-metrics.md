# ADR-0031: Süre dolumu temizliği ve operasyon ölçüleri
Durum: Kabul edildi

- `maintenance` modülü yalnızca SQL ile (diğer modüllere Java bağımlılığı yok) günlük temizlik yapar: süresi geçmiş misafir sepetleri, gönderilmiş/pes edilmiş e-postalar, kullanılmış/süresi dolmuş token'lar,
  siparişe dönüşmemiş checkout oturumları, kapanmış stok rezervasyonları. Parti (1000) ve parti sayısı (100) sınırlı; her parti ayrı işlem.
- Silinmeyenler: bekleyen e-postalar, sipariş/ödeme/iade/gönderi, webhook olayları, denetim kayıtları. Saklama süreleri mali müşavir ve hukuk danışmanıyla doğrulanmalı (KVKK).
- Spring Session JDBC kendi süre dolumunu temizler (burada yapılmaz).
- Operasyon ölçüleri (Micrometer/Prometheus) dakikada bir veritabanından okunup önbelleğe alınır (her scrape sorgu çalıştırmaz). DEAD e-posta sayısı artınca ERROR günlüğü.
- Çok süreçli çalışmada temizlik işi birden çok kez çalışır; silmeler idempotent olduğundan zararsız (yalnızca gereksiz yük).
