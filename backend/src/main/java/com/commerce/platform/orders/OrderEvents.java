package com.commerce.platform.orders;

import java.util.UUID;

/** Sipariş modülünün yayınladığı olaylar (ADR-0026). Dinleyiciler yayıncının işlemi içinde çalışır. */
public final class OrderEvents {

    private OrderEvents() {}

    /** Ödeme alındı ve sipariş PENDING_PAYMENT'tan CONFIRMED'e geçti. */
    public record Confirmed(UUID orderId, UUID checkoutSessionId) {}

    /** Ödemesi alınmamış sipariş iptal edildi (müşteri, misafir ya da ödeme süresi dolumu). */
    public record Cancelled(UUID orderId, UUID checkoutSessionId, String reason) {}
}
