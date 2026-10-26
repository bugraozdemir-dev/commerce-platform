# ADR-0001: Modüler monolith
Durum: Kabul edildi

Karar: Tek Spring Boot uygulaması, domain bazlı modüller (identity, catalog, pricing, cart, checkout,
inventory, orders, payments, fulfillment, notifications, admin, shared). Sınırlar Spring Modulith ile test edilir.

Gerekçe: Tek geliştirici; mikroservis operasyon maliyeti gereksiz. Modül sınırları ileride ayrıştırmaya izin verir.

Sonuç: Modüller arası erişim yalnızca modülün kök paketindeki açık API'ler üzerinden. `ModularityTests` CI'da çalışır.
