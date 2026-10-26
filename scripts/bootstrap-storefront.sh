#!/usr/bin/env bash
# Next.js iskeletini resmi create-next-app ile üretir (sürümü tahmin etmemek için, ADR-0003).
set -euo pipefail
cd "$(dirname "$0")/../apps"
rm -rf storefront
npx create-next-app@latest storefront \
  --typescript --tailwind --eslint --app --src-dir --import-alias "@/*" --use-npm
cd storefront
# tsconfig strict zaten açık gelir; doğrula:
grep -q '"strict": true' tsconfig.json && echo "strict: OK"
npx shadcn@latest init -d
npm i @tanstack/react-query react-hook-form zod @hookform/resolvers
npm i -D @playwright/test
echo "Tamam. Şimdi: npm run build"
