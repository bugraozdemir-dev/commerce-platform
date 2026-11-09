export const orderStatusLabels: Record<string, string> = {
  PENDING_PAYMENT: "Ödeme bekliyor",
  CONFIRMED: "Onaylandı",
  PROCESSING: "Hazırlanıyor",
  PARTIALLY_FULFILLED: "Kısmen gönderildi",
  FULFILLED: "Gönderildi",
  CANCELLED: "İptal edildi",
  COMPLETED: "Tamamlandı",
};

export function orderStatusVariant(
  status: string,
): "default" | "secondary" | "destructive" | "outline" {
  if (status === "CANCELLED") return "destructive";
  if (status === "PENDING_PAYMENT") return "secondary";
  if (status === "COMPLETED") return "outline";
  return "default";
}

export const paymentStatusLabels: Record<string, string> = {
  INITIATED: "Başlatıldı (sağlayıcı yanıtı bekleniyor)",
  PENDING: "Ödeme bekleniyor",
  SUCCEEDED: "Ödendi",
  FAILED: "Başarısız",
  CANCELLED: "İptal",
  REFUND_PENDING: "İade işleniyor",
  PARTIALLY_REFUNDED: "Kısmen iade edildi",
  REFUNDED: "İade edildi",
};

export const refundStatusLabels: Record<string, string> = {
  INITIATED: "Sağlayıcı yanıtı bekleniyor",
  PENDING: "İşleniyor",
  SUCCEEDED: "Tamamlandı",
  FAILED: "Başarısız",
};

export const refundReasonLabels: Record<string, string> = {
  CUSTOMER_REQUEST: "Müşteri talebi",
  DEFECTIVE_PRODUCT: "Kusurlu ürün",
  WRONG_ITEM: "Yanlış ürün",
  PRICE_ADJUSTMENT: "Fiyat düzeltmesi",
  DUPLICATE_PAYMENT: "Mükerrer ödeme",
  ORDER_CANCELLED: "Sipariş iptali",
  OTHER: "Diğer",
};

export const reviewReasonLabels: Record<string, string> = {
  LATE_SUCCESS: "Başarısız görünen ödeme sonradan başarılı oldu",
  DUPLICATE_PAYMENT: "Mükerrer ödeme",
  PAID_CANCELLED_ORDER: "İptal edilmiş siparişe ödeme geldi",
  PAID_ORDER_NOT_CONFIRMABLE: "Ödeme alındı ama sipariş onaylanamadı",
  AMOUNT_MISMATCH: "Webhook tutarı uyuşmuyor",
  CONFLICTING_FAILURE: "Başarılı ödemeye çelişkili başarısızlık bilgisi",
  REFUND_AMOUNT_MISMATCH: "İade tutarı uyuşmuyor",
  REFUND_STATE_CONFLICT: "İade durumu çelişkisi",
  STALE_PENDING: "Çok uzun süredir bekleyen ödeme",
  UNKNOWN_AT_PROVIDER: "Sağlayıcıda kaydı bulunamadı",
};

// Kalan tutarın iadesi yalnızca bu nedenlerde yapılabilir (sunucu da aynısını denetler).
export const remainderRefundReasons = [
  "DUPLICATE_PAYMENT",
  "PAID_CANCELLED_ORDER",
  "PAID_ORDER_NOT_CONFIRMABLE",
];

export const actorLabels: Record<string, string> = {
  CUSTOMER: "Müşteri",
  GUEST: "Misafir",
  ADMIN: "Yönetici",
  SYSTEM: "Sistem",
};

export const label = (
  map: Record<string, string>,
  key: string | null | undefined,
) => (key ? (map[key] ?? key) : "—");

export const promotionStateLabels: Record<string, string> = {
  ACTIVE: "Yürürlükte",
  SCHEDULED: "Planlandı",
  ENDED: "Bitti",
  INACTIVE: "Pasif",
};

export const targetTypeLabels: Record<string, string> = {
  BRAND: "Marka",
  CATEGORY: "Kategori (alt kategoriler dahil)",
  PRODUCT: "Ürün",
  VARIANT: "Varyant",
};

export const adminRoleLabels: Record<string, string> = {
  OWNER: "Sahip (her şey)",
  ORDER_MANAGER: "Sipariş yöneticisi",
  CATALOG_MANAGER: "Katalog yöneticisi",
  SUPPORT: "Destek (yalnızca sipariş okuma)",
};

export const shipmentStatusLabels: Record<string, string> = {
  REQUESTED: "Kargo yanıtı bekleniyor",
  CREATED: "Etiket hazır",
  IN_TRANSIT: "Yolda",
  DELIVERED: "Teslim edildi",
  CANCELLED: "İptal edildi",
};

export const shipBlockedLabels: Record<string, string> = {
  ORDER_NOT_SHIPPABLE:
    "Bu sipariş şu an gönderilemez (ödeme alınmamış ya da iptal/tamamlanmış).",
  SHIPMENT_IN_PROGRESS:
    "Kargodan yanıt alınamayan bir gönderi var. Önce onu sonuçlandırın ya da iptal edin.",
  NOTHING_TO_SHIP: "Gönderilecek adet kalmadı.",
};
