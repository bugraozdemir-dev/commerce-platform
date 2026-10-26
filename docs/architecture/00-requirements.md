# Gereksinimler (Faz 0) — v0.2

Master prompt'a ek/değişen kararlar. Değişiklikler ADR'lerde gerekçelendirilmiştir.

## Ticari model (değişiklik)
Ürün önce kendi işletmede kullanılacak, sonra başka firmalara **SaaS olarak, sizin barındırmanızla** satılacak.
Başlangıç: **tenant-ready, firma başına izole kurulum** (ADR-0002). Prompt'taki "tek satıcı" ifadesi,
"bir kurulumda tek satıcı" olarak okunur; kod firma bilgisine bağımlı yazılmaz.
Admin paneli **ayrı uygulamadır** (`apps/admin`, ADR-0007).

## Satılabilirlik gereksinimleri
- Marka, tema, para birimi, KDV oranları, e-posta şablonları, ödeme/kargo/e-fatura sağlayıcısı **konfigürasyon**dan gelir.
- Ödeme, kargo, e-fatura: adapter arayüzleri (sağlayıcı değişebilir).
- Metinler baştan çeviri dosyalarında (tr-TR varsayılan).
- Bağımlılık lisansları CI'da raporlanır; AGPL/GPL bağımlılık eklenmez (Faz 1'de lisans taraması).
- Admin paneli ürün kalitesinin parçasıdır; müşteri firmalar günlük operasyonu orada yapacak.
- Provisioning otomasyonu: yeni firma = bir komutla yeni ortam (Faz 2-3 arasına çekildi).
- Müşteri başına yedek/restore, izleme, alarm ve kontrollü sürüm dağıtımı (SaaS işletme gereği).

## Doğrulanması gereken (hukuk/muhasebe — kesin hüküm DEĞİL)
KVKK (veri sorumlusu/işleyen rolleri, veri işleme sözleşmesi, veri konumu), mesafeli satış/ön bilgilendirme, iptal-iade hakları, ETBİS, ticari elektronik ileti izni,
e-fatura/e-arşiv, vergi hesaplama. Satıştan önce hukuk ve mali müşavir onayı gerekir.

## Faz 0 kapsamı dışı
Ödeme, checkout, stok mantığı. Yalnızca temel: health, Flyway, Testcontainers, CI, modül sınırı testi.
