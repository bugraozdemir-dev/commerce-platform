# ADR-0007: Admin paneli ayrı uygulama
Durum: Kabul edildi (kullanıcı kararı)

Karar: `apps/admin` ayrı bir Next.js uygulaması; storefront'tan ayrı build, ayrı deployment, ayrı alt alan adı
(örn. `admin.firma.com`). Aynı backend'in `/api/v1/admin/**` uçlarını kullanır.

Gerekçe: saldırı yüzeyi ayrımı (storefront bundle'ında admin kodu yok), bağımsız dağıtım, ileride IP kısıtlama/MFA/WAF
kuralları yalnızca admin'e uygulanabilir.

Güvenlik tasarımı:
- Backend'de admin için **ayrı SecurityFilterChain** (`/api/v1/admin/**`), ayrı rol/yetki politikası (RBAC), MFA'ya genişletilebilir.
- **Ayrı oturum:** admin cookie'si (`ADMIN_SESSION`) host-only ve yalnızca admin alt alanında; admin zinciri yalnızca `ROLE_ADMIN` taşıyan `AdminPrincipal`'ı kabul eder, müşteri kimliği admin yetkisi veremez. Cookie adı ayrımının müşteri oturumlarıyla birlikte netleşmesi Faz 2'de (ADR-0008).
- Cookie/CSRF/CORS'u basit tutmak için admin uygulaması API'yi kendi Next.js reverse proxy'si (`/api/*`) üzerinden çağırır (ADR-0005 ile aynı yaklaşım).
- Admin uçları audit log yazar (Faz 1'de başlar).
- Ortak kod ihtiyacı (UI bileşenleri, OpenAPI'den üretilen TS client): `packages/` altında, **gerçekten ihtiyaç doğunca** eklenir
  (npm workspaces). Faz 1'de iki uygulama arasında kopyalama yerine API client paketi değerlendirilir.

Maliyet: iki frontend'in bakımı ve iki build/deploy hattı. Kabul edildi.
