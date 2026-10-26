# ADR-0002: SaaS (sizin barındırdığınız), tenant-ready, firma başına izole kurulum
Durum: Kabul edildi (kullanıcı kararı: SaaS, kendisi barındıracak)

Karar: Ürün SaaS olarak sizin tarafınızdan barındırılır. Başlangıçta her müşteri firma için **ayrı veritabanı
(ayrı DB, aynı yönetilen PostgreSQL sunucusu/cluster olabilir) ve ayrı backend/storefront/admin deployment'ı** çalışır.
Kod tenant-ready yazılır: marka, KDV, para birimi, sağlayıcılar, e-posta şablonları konfigürasyondan gelir.

Neden multi-tenant değil (şimdilik): veri izolasyonu doğal, `tenant_id` unutulması gibi sızıntı riski yok,
tek geliştirici için daha az karmaşıklık, müşteri başına ödeme/kargo/e-fatura ayarı kolay.

SaaS olmasının getirdiği zorunluluklar (önceki varsayımdan fark):
- **Provisioning otomasyonu Faz 6'dan öne çekilir** (Faz 2-3 arası): yeni firma = script ile DB + config + deploy + domain.
- Müşteri başına yedekleme/restore, izleme ve alarm; sürüm yükseltmeleri tüm kurulumlara kontrollü dağıtım (canary → hepsi).
- Hukuki: müşteri firma genellikle "veri sorumlusu", siz "veri işleyen" konumunda olabilirsiniz; veri işleme sözleşmesi,
  hizmet seviyesi (SLA), veri konumu/yurt dışı aktarım konularını hukuk danışmanıyla DOĞRULATIN.
- Faturalama/abonelik (müşteri firmaya siz nasıl ücret keseceksiniz) ayrı bir ürün konusu; şimdilik kapsam dışı.
- İleride "platform operatörü" konsolu (tüm kurulumları yönetmek için) gerekebilir; ayrı iş, kapsam dışı.

Gözden geçirme tetikleyicisi: ~10+ aktif müşteri veya kurulum başına maliyet/operasyon yükü sürdürülemez olursa
multi-tenant (schema veya RLS) değerlendirilir. Tenant-ready kod bu geçişi ucuzlatır.
