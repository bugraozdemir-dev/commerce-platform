# ADR-0008: Admin kimlik doğrulama detayları
Durum: Kabul edildi (Faz 1a)

- **Ayrı tablo:** `admin_users` (müşterilerden bağımsız). Roller: OWNER, CATALOG_MANAGER, ORDER_MANAGER, SUPPORT. Yetki: `ROLE_ADMIN` + `ROLE_ADMIN_<ROL>`.
- **Parola:** bcrypt(12), `DelegatingPasswordEncoder` ile ("{bcrypt}"). Argon2'ye geçiş gerekirse delegating yapı sayesinde kullanıcılar kesintisiz taşınır.
- **Brute force:** 5 hatalı denemede 15 dk kilit (tek atomik UPDATE). Kilitli/yanlış parola/olmayan kullanıcı/pasif hesap aynı 401'i döner (kullanıcı keşfini önler). IP bazlı rate limit ayrıca gerekir (reverse proxy/WAF veya Faz 6; Redis yok).
- **Oturum:** Sunucu tarafı HttpSession, cookie `ADMIN_SESSION` (HttpOnly, SameSite=Lax, prod'da Secure), 30 dk boşta zaman aşımı, girişte session ID yenileme.
- **CSRF:** Açık. `XSRF-TOKEN` cookie'si (JS okur) + `X-XSRF-TOKEN` header. Önce `GET /api/v1/admin/auth/csrf`.
- **İlk admin:** `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` (min 12 karakter) yalnızca `admin_users` boşsa OWNER yaratır. Provisioning script'i bunu kullanır.
- **Audit:** `admin_audit_log` (giriş başarılı/başarısız, çıkış). `AdminAuditService` modülün genel API'sidir; diğer modüllerin admin uçları da kullanır. Parola/sır yazılmaz.

## Bilinçli teknik borç
1. **Oturumlar bellekte** (Tomcat). Restart'ta düşer, çok instance'ta paylaşılmaz. Faz 2'de müşteri oturumlarıyla birlikte Spring Session JDBC'ye geçilecek; o zaman admin/müşteri cookie adı ayrımı da yeniden ele alınacak (ADR-0007'deki "ayrı cookie adı" şimdilik host ayrımı + ayrı principal tipi ile sağlanıyor).
2. **MFA yok** (yapı genişletilebilir; kolon ve akış Faz 6 öncesi eklenecek).
3. **Proxy arkasında istemci IP'si:** `getRemoteAddr()` kullanılıyor. Güvenilir reverse proxy arkasında `server.forward-headers-strategy` yapılandırılmalı; güvenmeden açmak IP sahteciliğine yol açar.
