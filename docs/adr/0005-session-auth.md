# ADR-0005: Cookie tabanlı sunucu oturumu (JWT değil)
Durum: Kabul edildi (taslak; Faz 2'de kesinleşir)

Karar: HttpOnly + Secure + SameSite cookie, sunucu tarafı oturum, CSRF koruması açık.
Gerekçe: Tarayıcı odaklı B2C; oturum iptali kolay; token'ın JS'e açılmaması XSS etkisini azaltır.

Dağıtım: Next.js ve API aynı site (aynı ana domain) altında olmalı. Tercih: Next.js'te `/api/*` reverse proxy → SameSite/CSRF/CORS basit kalır.
Admin: ayrı uygulama, ayrı oturum cookie'si ve ayrı filter chain (bkz. ADR-0007).
Faz 0'da yalnızca health uçları açık, geri kalan her şey kapalıdır.
