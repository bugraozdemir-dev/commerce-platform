# ADR-0006: Altyapı başlangıcı
Durum: Kabul edildi

- Yerel: Docker Compose (PostgreSQL). Backend/frontend yerelde doğrudan çalıştırılır; container'lar Faz 5-6'da.
- Redis, Kubernetes, mikroservis yok; somut ihtiyaç doğunca ADR ile eklenir.
- Outbox + worker: PostgreSQL tabanlı (Faz 4).
- CI: GitHub Actions; backend `./mvnw verify` (Testcontainers), storefront lint + tsc + build.
