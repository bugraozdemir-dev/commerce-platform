# commerce-platform

Türkiye pazarına yönelik B2C e-ticaret platformu (modüler monolith). Durum: **Faz 0 – bootstrap (henüz çalıştırılıp doğrulanmadı).**

## Gereksinimler
Java 21, Docker (Testcontainers ve PostgreSQL için), Node.js (Next.js'in desteklediği aktif LTS, bkz. ADR-0003), Maven (yalnızca wrapper'ı üretmek için, bir kez).

## 1) Backend
```bash
cd backend
mvn -N wrapper:wrapper        # Maven Wrapper'ı üretir (bir kez), sonra mvnw/.mvn'i commit et
./mvnw -B verify              # Testcontainers ile gerçek PostgreSQL üzerinde Flyway + health + modül testi
```
Çalıştırmak için:
```bash
cp ../.env.example ../.env
docker compose -f ../infra/docker-compose.yml --env-file ../.env up -d
./mvnw spring-boot:run
curl localhost:8080/actuator/health      # {"status":"UP"}
```
> pom.xml'deki Boot/Modulith patch sürümlerini ilk build öncesi start.spring.io'dan doğrula (ADR-0003).

## 2) Storefront
```bash
bash scripts/bootstrap-storefront.sh     # create-next-app + shadcn/ui + bağımlılıklar
cd apps/storefront && npm run lint && npx tsc --noEmit && npm run build
```

## 3) Admin paneli (ayrı uygulama, ADR-0007)
```bash
bash scripts/bootstrap-admin.sh
cd apps/admin && npm run lint && npx tsc --noEmit && npm run build
```

## 4) CI
`.github/workflows/ci.yml` — backend `verify`, storefront ve admin için lint + tsc + build.

## Dokümantasyon
`docs/architecture/00-requirements.md`, `docs/architecture/erd.md`, `docs/adr/` (ADR-0002 SaaS modeli, ADR-0007 ayrı admin).
