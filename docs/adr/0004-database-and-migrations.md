# ADR-0004: PostgreSQL, Flyway, UUID, para
Durum: Kabul edildi

- PostgreSQL; şema yalnızca Flyway ile. Yayınlanmış migration değiştirilmez, yeni migration eklenir.
- `ddl-auto: validate`; Hibernate şema üretmez.
- Birincil anahtar: UUID (uygulamada üretilir; sıralı/UUIDv7 tercihi Faz 1'de değerlendirilecek).
- Para: tam sayı minor unit (kuruş, BIGINT) + `currency CHAR(3)`. Float/double yok.
- Zaman: TIMESTAMPTZ, uygulama UTC.
- Stok güvenliği DB seviyesinde: CHECK (on_hand >= 0, reserved >= 0, reserved <= on_hand) ve atomik koşullu UPDATE.
