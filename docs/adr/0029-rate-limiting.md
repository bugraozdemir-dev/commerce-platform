# ADR-0029: Hız sınırlama
Durum: Kabul edildi

- İstemci adresi başına, bellekte, sabit pencere sayacı (tek backend süreci için; çok süreçte ortak depo gerekir). Servlet filtresi olarak Spring Security'den ÖNCE çalışır: reddedilen istek oturum/CSRF işine girmez.
- Aşılırsa 429 + Retry-After + standart ApiError (RATE_LIMITED). Kurallar: giriş, kurtarma, kayıt, kupon deneme, checkout yazma, misafir sipariş, sepet yazma, katalog/görsel okuma, admin, varsayılan. Webhook'lar muaf (imza ve olay kimliği korur).
- trust-forwarded-for=true: X-Forwarded-For'un İLK değeri istemcidir (ters vekil istemci başlığını EZMELİ). Başlığı olmayan istek sunucudan sunucuya çağrı sayılır ve sınırlanmaz;
  bu yüzden backend portu internete açılmaz, yalnızca ters vekilin ağından erişilir.
- Tablo üst sınırı 200.000 kayıt; dolarsa süresi geçenler temizlenir, hâlâ doluysa izin verilir (fail-open).
- Varsayılan KAPALI (geliştirme/test); üretimde açık olması başlangıç denetimiyle zorunlu kılınır.
- Hesap kilidi (5 hata/15 dk) bundan bağımsız ve hesap bazlıdır; bu sınırlar IP bazlıdır.
