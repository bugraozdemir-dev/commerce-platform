# ADR-0013: Müşteri adresleri
Durum: Kabul edildi (Faz 2d)

- Müşteri başına en fazla 10 adres. Kontrol, müşteri satırı kilitlenerek yapılır (eşzamanlı eklemeler sıraya girer).
- Her müşterinin en fazla bir varsayılan adresi vardır: kısmi benzersiz indeks `(customer_id) WHERE is_default`.
  İlk adres otomatik varsayılan olur. Varsayılan adres silinirse en son güncellenen adres yerine geçer.
- Telefon E.164 biçiminde saklanır (`+905XXXXXXXXX`); yalnızca Türkiye cep numaraları (kargo SMS bildirimleri için).
- İl/ilçe/mahalle serbest metin. Kargo entegrasyonu (Faz 5) il/ilçe kodları isterse seçmeli listeye geçilir.
- Başka müşterinin adresine erişim 404 döner (varlık bilgisi sızdırılmaz).
- Sipariş sırasında adres sipariş kaydına KOPYALANIR (snapshot, Faz 3); adres silme/değiştirme geçmiş siparişleri etkilemez.
- Fatura bilgileri (TCKN, vergi no/dairesi, unvan) bu adımda YOK. E-fatura fazında ayrı `invoice_profiles` tablosu olarak gelecek.
  DOĞRULANACAK: hangi durumda hangi alan zorunlu (mali müşavir); TCKN KVKK açısından hassastır, gereksiz toplanmaz.
- Kişisel veri: adres/telefon loglara yazılmaz. KVKK silme/anonimleştirme süreci ayrı bir iş (Faz 6).
