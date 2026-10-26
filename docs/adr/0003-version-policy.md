# ADR-0003: Sürüm politikası
Durum: Kabul edildi

- Java 21 LTS.
- Spring Boot: 3.5.x hattı (Boot 3.4 açık kaynak desteği bitti; 4.0.x mevcut). 4.0.x'e geçiş, Spring Modulith 2.x ve
  tüm bağımlılıkların uyumu doğrulandıktan sonra ayrı ADR ile.
- Spring Modulith: Boot 3.5 ile uyumlu 1.4.x.
- Next.js ve Node: iskelet `create-next-app` ile üretilir; Node için Next.js'in desteklediği aktif LTS kullanılır.
- Kilitleme: `package-lock.json` commit edilir; Maven sürümleri BOM/parent üzerinden.

UYARI: pom.xml'deki patch sürümleri bu oturumda internet olmadan kesin doğrulanamadı. İlk build öncesi
start.spring.io ve Maven Central'dan en güncel uyumlu patch'ler kontrol edilmeli.
