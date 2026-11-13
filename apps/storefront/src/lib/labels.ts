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
