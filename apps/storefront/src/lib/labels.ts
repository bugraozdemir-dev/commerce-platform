export const orderStatusLabels: Record<string, string> = {
  PENDING_PAYMENT: "Ödeme bekleniyor",
  CONFIRMED: "Siparişiniz alındı",
  PROCESSING: "Hazırlanıyor",
  PARTIALLY_FULFILLED: "Kısmen kargoya verildi",
  FULFILLED: "Kargoya verildi",
  COMPLETED: "Teslim edildi",
  CANCELLED: "İptal edildi",
};

export const cartIssueLabels: Record<string, string> = {
  UNAVAILABLE: "Bu ürün artık satışta değil",
  OUT_OF_STOCK: "Tükendi",
  INSUFFICIENT_STOCK: "İstenen adet stokta yok",
};

export const shipmentStatusLabels: Record<string, string> = {
  CREATED: "Hazırlanıyor, kargoya verilecek",
  IN_TRANSIT: "Yolda",
  DELIVERED: "Teslim edildi",
};

// Bilinmeyen firma kodu olduğu gibi gösterilir.
export const carrierNames: Record<string, string> = {
  ARAS: "Aras Kargo",
  YURTICI: "Yurtiçi Kargo",
  MNG: "MNG Kargo",
  PTT: "PTT Kargo",
  SURAT: "Sürat Kargo",
  UPS: "UPS",
  HEPSIJET: "HepsiJET",
};

export const membershipStatusLabels: Record<string, string> = {
  PENDING: "İnceleniyor",
  APPROVED: "Onaylandı",
  REJECTED: "Reddedildi",
  REVOKED: "İptal edildi",
  EXPIRED: "Süresi doldu",
  WITHDRAWN: "Geri çekildi",
};
