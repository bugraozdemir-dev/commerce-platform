# ADR-0011: Müşteri kimliği (Faz 2) planı ve varsayımlar
Durum: Kabul edildi (taslak; alt adımlarda kesinleşir)

## Alt adımlar
- 2a: Oturumlar Spring Session JDBC'ye taşınır; admin/müşteri çerez adı ayrımı. (ADR-0008 borç #1 kapanır)
- 2b: Müşteri kaydı, giriş, çıkış, "ben kimim"; KVKK/ticari ileti rızası alanları.
- 2c: E-posta (yerelde Mailpit), e-posta doğrulama, şifre sıfırlama.
- 2d: Müşteri adresleri.
- 2e: Misafir sepeti (çerezde rastgele anahtar, 30 gün) ve giriş sonrası sepet birleştirme.
- 2f: Müşteri grupları ve öğrenci üyeliği (belge yükleme + yönetici onayı). İndirimin kendisi Faz 3'te (kampanya modülü);
  `pricing`, `CustomerGroups.activeGroupCodes` ile grup üyeliğini okur.

## Varsayımlar (itiraz edilmezse bu şekilde ilerlenir)
- Çerez adları: `ADMIN_SESSION` (yalnızca /api/v1/admin/**), `CUSTOMER_SESSION` (diğer her yol).
  Yol bazlı seçim tek bir CookieSerializer'da yapılır; bir çerez diğer tarafın yolunda hiç okunmaz.
- Müşteri oturumu 7 gün boşta kalma süresi, admin 30 dakika.
- Şifre: en az 10 karakter, en çok 72 bayt (bcrypt sınırı; Türkçe harfler 2 bayt sayılır); bileşim kuralı yok (NIST yaklaşımı). Sızdırılmış şifre listesi kontrolü sonraya.
- E-posta doğrulaması 2c'ye kadar yok; kayıt olan hesap doğrulanmamış sayılır. Ödeme adımında doğrulama şartı koyulup
  konmayacağı Faz 3'te kararlaştırılır.
- Kayıtta var olan e-posta için 409 EMAIL_TAKEN döner (kayıtta otomatik giriş yaptığımız için nötr yanıt kullanılamıyor).
  Bedel: e-posta keşfi. Hafifletme: IP bazlı sınırlama (Faz 6). Şifre sıfırlama isteği ise nötr (her zaman 202).
- Rıza: üyelik sözleşmesi/aydınlatma metni kabulü zorunlu ve sürümlü saklanır; ticari elektronik ileti izni AYRI,
  isteğe bağlı ve varsayılanı kapalıdır. DOĞRULANACAK: metinler ve izin kuralları (KVKK, ETK) hukuk danışmanıyla.
- Öğrencilik doğrulaması: belge yükleme + yönetici onayı (önceki öneri). Belge saklama KVKK açısından hassastır; 2e'de ele alınır.
- Hesap kilidi, admin ile aynı (5 hata/15 dk). Müşteride bu, başkasının hesabını kilitlemeye yarayabilir (DoS);
  IP bazlı sınırlama (proxy/WAF) Faz 6'da eklenecek.
