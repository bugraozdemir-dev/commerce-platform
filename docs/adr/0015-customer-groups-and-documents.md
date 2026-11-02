# ADR-0015: Müşteri grupları, üyelik onayı ve belge saklama
Durum: Kabul edildi (Faz 2f)

## Gruplar
- `customer_groups`: kod (büyük harf), ad, geçerlilik süresi (gün), aktiflik. Varsayılan olarak `STUDENT` (365 gün) tohumlanır; OWNER yönetir.
- Üyelik durumları: PENDING, APPROVED, REJECTED, REVOKED, EXPIRED, WITHDRAWN. Bir müşterinin bir grupta en fazla bir "açık"
  üyeliği (PENDING veya APPROVED) olabilir: kısmi benzersiz indeks. Süresi dolan APPROVED üyelik tembel olarak EXPIRED yapılır
  (yeni başvuruda) ve sorgularda `valid_until > now()` ile elenir; periyodik temizlik Faz 6.
- Onay/red/iptal tek atomik UPDATE ile yapılır (eşzamanlı çift karar mümkün değil). İnceleme yetkisi: OWNER ve SUPPORT.
- İndirim bu fazda YOK. Faz 3'te `pricing`, `CustomerGroups.activeGroupCodes(customerId)` ile okuyacak.

## Belge saklama
- Nesne depolama (S3 uyumlu): yerelde MinIO, üretimde bulut/S3. Bucket herkese kapalı. Veritabanında yalnızca anahtar ve meta veri.
- Yükleme: en çok 5 MB; PDF/JPEG/PNG; tür dosya içeriğinden (magic bytes) belirlenir, istemcinin `Content-Type`'ı ve dosya adı yok sayılır.
  Anahtar rastgele UUID. Yükleme veritabanı işleminin dışında yapılır (dış çağrı uzun işlem içinde olmasın).
- Karar (onay/red/geri çekme) anında belgenin silinmesi outbox olayı (`DOCUMENT_DELETE`) olarak yazılır; işçi siler ve satırdaki
  anahtarı temizler. Karardan sonra belge admin tarafından görüntülenemez. Yalnızca onay kaydı kalır.
- Admin belgeyi arka plan akışıyla indirir (`Content-Disposition: attachment`, `nosniff`, önbelleğe alınmaz); her görüntüleme audit loguna yazılır.
- Eksikler (Faz 6): virüs taraması, sahipsiz nesne temizliği, karara bağlanmayan başvuruların süre aşımı, depolama şifreleme/erişim politikası.
- DOĞRULANACAK (hukuk danışmanı): öğrenci belgesi kişisel veri içerir (kimlik no, fotoğraf olabilir). Aydınlatma metni, açık rıza
  ihtiyacı, saklama süresi ve işleme amacı KVKK'ya göre doğrulanmalı.
