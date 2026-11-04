# ADR-0020: Kampanya motoru, kupon ve müşteri grubu indirimi (Faz 3e)
Durum: Kabul edildi

## Model
- `promotions`: ad, isteğe bağlı kupon kodu (büyük harf, benzersiz, DEĞİŞMEZ), aktiflik, tarih aralığı, öncelik, `stackable`, etki
  (PERCENT: `percent_bps` 1-10000 | AMOUNT: `amount_minor`), kampanya başına azami indirim, asgari tutar, toplam ve müşteri başına kullanım limiti.
- `promotion_groups`: hedef kitle (boş = herkes). `promotion_targets`: hedef ürünler (boş = tüm ürünler); BRAND, CATEGORY (alt kategoriler dahil),
  PRODUCT, VARIANT. `promotion_redemptions`: kullanım kaydı (sipariş başına); iptal edilen siparişin kullanımı sayılmaz.
- Kampanya silinmez; pasife alınır.

## Seçim ve hesap (PromotionEngine, saf fonksiyon)
1. Her kampanya tam fiyat üzerinden tek başına değerlendirilir (uygun kalem yok / asgari tutar yok / indirim 0 ise elenir).
2. Birleşemeyenler arasında en çok indirim sağlayan seçilir (beraberlik: yüksek öncelik, sonra küçük kimlik); diğerleri SUPERSEDED.
3. Sıra: seçilen birleşemeyen, sonra birleşebilirler (öncelik azalan, kimlik artan). Her biri, önceki indirimlerden KALAN kalem tutarı üzerinde hesaplanır.
4. Toplam indirim, kalem toplamının `app.pricing.max-total-discount-percent` yüzdesini (varsayılan 70) aşamaz; aşan kampanya kırpılır, kalan tüm kampanyalar CAP_REACHED olur.
- Yüzde: kalem başına tabana yuvarlanır. Tutar: uygun kalemlere orantılı, kuruş farkı en büyük kalan paya göre dağıtılır. Kampanya başına azami indirim aynı yöntemle kırpar.
- Satışta olmayan (UNAVAILABLE) kalemler motora girmez ve toplamlara dahil edilmez.

## Kupon sonuçları
APPLIED | SUPERSEDED (geçerli, ama daha avantajlı kampanya uygulandı; hak harcanmaz) | INVALID + neden: UNKNOWN, NOT_STARTED, EXPIRED, LOGIN_REQUIRED,
NOT_ELIGIBLE, EXHAUSTED, LIMIT_REACHED, NOT_APPLICABLE, MINIMUM_NOT_MET, DISCOUNT_CAP_REACHED. Önizleme nedeni gösterir; oturum oluşturma INVALID kuponu 409 ile reddeder.
Kupon varlığı neden kodundan anlaşılır; kaba kuvvet denemelerine karşı hız sınırı Faz 6.

## Limitler
Sayım: iptal edilmemiş siparişlere bağlı kullanım kayıtları. Müşteri başına limitli ya da grup kampanyaları giriş gerektirir.
Sipariş onayında (aynı işlemde): kampanya satırları `FOR UPDATE` ile (kimlik sırasıyla) kilitlenir, limit yeniden sayılır, aşılırsa 409 PRICE_CHANGED ve tüm işlem geri alınır.
Önizleme/oturum limitleri "okuma anındaki" durumu gösterir; garanti sipariş onayındadır.

## Teklif ve sipariş
Teklif özeti (hash) indirimleri içerir; onayda fiyat yeniden hesaplanır, fark varsa PRICE_CHANGED (kampanya bitti, hak tükendi, üyelik süresi doldu...).
Oturum, kullanılan kupon kodunu saklar (`checkout_sessions.coupon_code`). Sipariş kalemi: `unit_price_minor` indirim ÖNCESİ birim fiyat,
`discount_minor` kalem indirimi, `line_total_minor = unit * adet - indirim` (CHECK). `order_discounts`: kampanya bazlı döküm (snapshot, FK yok).

## Kapsam dışı / sonraya
Sepet ekranı indirimleri göstermez (liste fiyatı); kargo kampanyası, "X al Y öde", hediye ürün; kampanya raporları; kupon kaba kuvvet koruması (Faz 6);
iade sırasında indirim dağıtımı (Faz 4).
DOĞRULANACAK: indirim ilanı ve kampanya koşullarının gösterimi (hukuk danışmanı); indirimin KDV'ye dağılımı ve yuvarlama (mali müşavir).
