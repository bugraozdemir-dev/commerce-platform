# ADR-0016: Checkout, kargo yöntemleri ve Faz 3 planı
Durum: Kabul edildi (Faz 3a; sonraki alt adımlarda kesinleşir)

## Alt adımlar
3a kargo yöntemleri; 3b checkout oturumu + durum makinesi + fiyat teklifi; 3c stok rezervasyonu ve depo tahsisi;
3d sipariş oluşturma + anlık görüntüler + idempotency; 3e kampanya motoru ve grup indirimleri; 3f admin sipariş ekranları.
Ödeme Faz 4: sipariş Faz 3'te PENDING_PAYMENT oluşur.

## Kargo yöntemleri (3a)
- `shipping_methods`: her yöntem bir firmaya (`carrier_code`: ARAS, YURTICI...) bağlıdır; kendi ücreti, ücretsiz kargo eşiği, KDV oranı ve
  tahmini teslim süresi vardır. Müşteri checkout'ta yöntemi seçer. Faz 5 entegrasyonu `carrier_code` ile doğru adaptörü seçer.
- Ücret = eşik tanımlı ve ara toplam >= eşik ise 0, değilse taban ücret. Eşik, KAMPANYA SONRASI ara toplam üzerinden uygulanır
  (kampanya motoru gelene kadar liste fiyatı). Tutarlar KDV dahil, kuruş cinsinden.
- Müşteriye yansıtılan ücret, kargo firmasına ödenen maliyetten bağımsızdır. Desi/ağırlık/bölge bazlı ücret gerekirse
  yönteme bağlı kademe tablosu eklenir; `ShippingQuotes` arayüzü değişmez.
- Yöntem silinmez, pasife alınır; sipariş, yöntem adı/firma/ücret/KDV'yi kendi kaydına kopyalar (Faz 3d).
- Başlangıç verisi tohumlanmaz: yöntemi admin oluşturur (yanlışlıkla ücretsiz kargo riskini önler). Aktif yöntem yoksa checkout hata verir.
- DOĞRULANACAK (mali müşavir): kargo ücretinin KDV oranı ve faturadaki gösterimi.
- - Varsayılan yöntem: en fazla bir yöntem `is_default` olabilir (kısmi benzersiz indeks); varsayılan yöntem aktif olmalı (CHECK).
    Checkout'ta müşteri seçmediyse varsayılan bayraklı yöntem, yoksa müşterinin ödeyeceği ücreti en düşük olan (eşitlikte sıra önceliği) yöntem seçili gelir.
