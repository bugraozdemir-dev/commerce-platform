# ADR-0026: Checkout oturumunun tamamlanması (COMPLETED / FAILED)
Durum: Kabul edildi

- orders modülü OrderEvents.Confirmed (ödeme ile sipariş onaylandı) ve OrderEvents.Cancelled (ödemesi alınmamış sipariş iptal edildi) olaylarını yayınlar;
  checkout modülü senkron (@EventListener, yayıncının işlemi içinde) dinler: oturum PROCESSING -> COMPLETED / FAILED. Aynı işlemde commit olduğu için tutarsız ara durum yoktur.
- Güncellemeler koşulludur (yalnızca PROCESSING); tekrar ve yarış zararsızdır. Ödenmiş siparişin yönetici iptali olay yayınlamaz: oturum COMPLETED kalır.
- Tek bir ödeme denemesinin başarısızlığı oturumu etkilemez (sipariş PENDING_PAYMENT'ta, müşteri yeniden dener).
- İptal edilmiş siparişe geç gelen başarılı ödeme oturumu geri açmaz (FAILED kalır); durum ödeme inceleme kuyruğunda (PAID_CANCELLED_ORDER) görünür.
- V21, mevcut PROCESSING oturumları siparişlerine göre düzeltir.
