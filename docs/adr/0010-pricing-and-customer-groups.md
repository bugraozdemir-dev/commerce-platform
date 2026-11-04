# ADR-0010: Fiyatlandırma, kampanyalar ve müşteri grupları
Durum: Kabul edildi. Üyelik kısmı uygulandı (Faz 2f); kampanya/indirim uygulaması Faz 3e.

## Fiyat modeli
- `product_variants.price_minor` LİSTE fiyatıdır (KDV dahil, kuruş). Kampanya bu alanın üzerine yazmaz; kampanya bitince "geri alınacak" bir şey yoktur.
- Müşterinin ödeyeceği geçerli fiyat SAKLANMAZ, hesaplanır: liste fiyatı + uygulanabilir kampanyalar.
- Fiyatın tek sahibi `pricing` modülüdür (`PriceQuotes`). Diğer modüller liste fiyatını doğrudan okumaz; `pricing`'ten teklif alır
  (liste fiyatı, nihai fiyat, para birimi, KDV oranı). Fiyat listesi (bayi/grup fiyatı) ya da çoklu para birimi sonradan yalnızca
  `pricing` içinde eklenir; sepet, checkout ve sipariş kodu değişmez.
- KDV ayrıştırma kuralı `TaxMath`'tedir (ADR-0017).

## Müşteri grupları
- Uygulandı (Faz 2f): grup tanımı, başvuru + belge + yönetici onayı, süreli üyelik. `CustomerGroups.activeGroupCodes(customerId)` yalnızca
  onaylı, süresi dolmamış ve aktif gruplardaki üyelikleri döner. Misafir her zaman liste fiyatını görür.
- İndirimin kendisi grup tanımında DEĞİL kampanya modülündedir (Faz 3e); aynı kural iki yerde yazılmasın.

## Kampanya (Faz 3e; tasarım)
- Hedef kitle: herkes ya da seçili gruplar. Hedef ürünler: marka, kategori, ürün veya varyant. Etki: yüzde veya tutar indirimi.
  Tarih aralığı, öncelik, birleşme kuralı vardır.
- Güvenlik freni: toplam indirim üst sınırı ve fiyatın sıfırın altına inememesi tek yerde (`pricing`) uygulanır.
- Kargo ücretsiz eşiği KAMPANYA SONRASI ara toplama bakar (ADR-0016).
- Kampanya sonucu indirim, sipariş kalemlerine dağıtılır; iade bu dağıtıma göre hesaplanır (Faz 4).

## Sipariş anlık görüntüsü (Faz 3d)
Sipariş kalemi: liste fiyatı, uygulanan indirimlerin dökümü, müşteri grubu, nihai fiyat, KDV oranı ve tutarı. Sonradan kampanya/üyelik/fiyat
değişse de geçmiş siparişler bozulmaz.

## Gösterim ve önbellek
Kişiye özel fiyat herkese açık önbelleğe girmez. Ürün sayfası liste fiyatıyla gelir; grup fiyatı giriş yapmış kullanıcı için ayrı istekle
tamamlanır. SEO structured data yalnızca herkese açık fiyatı içerir.

## `compare_at_price_minor`
Elle girilen "eski fiyat" kampanya gösteriminde KULLANILMAZ; kampanyalı üstü çizili fiyatı `pricing` hesaplar.

## Doğrulanacaklar
İndirim ilanı/kampanya gösterimi mevzuatı (hukuk danışmanı); KDV ve yuvarlama kuralları (mali müşavir).
