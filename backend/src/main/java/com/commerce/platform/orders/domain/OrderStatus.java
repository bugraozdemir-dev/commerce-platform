package com.commerce.platform.orders.domain;

/** Sipariş durum makinesi (ADR-0019). Checkout, ödeme ve stok rezervasyonu durumlarından AYRIDIR. */
public enum OrderStatus {
    PENDING_PAYMENT, CONFIRMED, PROCESSING, PARTIALLY_FULFILLED, FULFILLED, CANCELLED, COMPLETED;

    public boolean canTransitionTo(OrderStatus next) {
        return switch (this) {
            case PENDING_PAYMENT -> next == CONFIRMED || next == CANCELLED;
            case CONFIRMED -> next == PROCESSING || next == CANCELLED;
            case PROCESSING -> next == CONFIRMED || next == PARTIALLY_FULFILLED || next == FULFILLED || next == CANCELLED;
            case PARTIALLY_FULFILLED -> next == FULFILLED;
            case FULFILLED -> next == COMPLETED;
            case CANCELLED, COMPLETED -> false;
        };
    }

    public boolean isTerminal() {
        return this == CANCELLED || this == COMPLETED;
    }
}
