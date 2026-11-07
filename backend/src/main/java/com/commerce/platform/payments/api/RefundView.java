package com.commerce.platform.payments.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** status: INITIATED (sağlayıcıdan yanıt bekleniyor/alınamadı) | PENDING | SUCCEEDED | FAILED. Tutarlar KDV dahil, kuruş. */
public record RefundView(UUID id, UUID paymentId, UUID orderId, String kind, String status, long amountMinor, long shippingMinor,
                         String currency, String reason, String note, String failureCode, Instant createdAt, List<RefundItemView> items) {}
