package com.commerce.platform.payments.domain;

/** Ödeme durum makinesi (ADR-0021). Checkout, sipariş ve rezervasyon durumlarından AYRIDIR. */
public enum PaymentStatus {
    INITIATED, PENDING, SUCCEEDED, FAILED, CANCELLED, REFUND_PENDING, PARTIALLY_REFUNDED, REFUNDED;

    public boolean canTransitionTo(PaymentStatus next) {
        return switch (this) {
            case INITIATED -> next == PENDING || next == SUCCEEDED || next == FAILED || next == CANCELLED;
            case PENDING -> next == SUCCEEDED || next == FAILED || next == CANCELLED;
            case FAILED, CANCELLED -> next == SUCCEEDED; // geç gelen sağlayıcı sonucu (needs_review ile)
            case SUCCEEDED -> next == REFUND_PENDING;
            case REFUND_PENDING -> next == PARTIALLY_REFUNDED || next == REFUNDED || next == SUCCEEDED;
            case PARTIALLY_REFUNDED -> next == REFUND_PENDING || next == REFUNDED;
            case REFUNDED -> false;
        };
    }

    /** Açık (sonucu henüz belli olmayan) ödeme. */
    public boolean isActive() {
        return this == INITIATED || this == PENDING;
    }
}
