# ADR-0025: Admin kullanıcı yönetimi
Durum: Kabul edildi

- Hesabı yalnızca OWNER oluşturur/günceller. Şifreyi kimse bilmez: davet (72 sa) ve sıfırlama (2 sa) e-postadaki tek kullanımlık bağlantıyla yapılır; token'ın yalnızca SHA-256 özeti saklanır.
  Bağlantı admin uygulamasına gider: `/set-password#token=...` ('#' sonrası sunucuya/referrer'a gitmez). Yeni davet/sıfırlama, kullanılmamış eski token'ları geçersiz kılar.
- Davetli hesap, kimsenin bilmediği rastgele bir hash ile oluşur (password_set_at boş); şifre belirlenene kadar giriş mümkün değildir.
- Rol/durum değişince hedefin ADMIN oturumları silinir (yetki gecikmesi olmasın). Müşteri oturumlarına dokunulmaz (principal türü kontrol edilir).
- Kendi rolünü/durumunu değiştirme yasak (SELF_CHANGE). Son aktif OWNER pasife alınamaz/düşürülemez (LAST_OWNER); kontrol `pg_advisory_xact_lock` altında yapılır (iki OWNER birbirini aynı anda kapatamaz).
- Kendi şifreni değiştir: mevcut şifre doğrulanır; diğer tüm oturumlar kapanır, mevcut kalır. Şifre kuralı: >= 12 karakter, <= 72 bayt, e-postayla aynı olamaz.
- Bilinçli eksikler: admin "şifremi unuttum" (kendi kendine) ve MFA yok; son OWNER şifresini unutursa kurtarma ADMIN_BOOTSTRAP_* ve veritabanı üzerindendir. Hız sınırı proxy/WAF'ta (Faz 6).
