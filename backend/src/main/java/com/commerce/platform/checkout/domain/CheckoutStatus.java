package com.commerce.platform.checkout.domain;

/** Checkout oturumu durum makinesi (ADR-0017). Sipariş, ödeme ve stok rezervasyonu durumlarından AYRIDIR. */
public enum CheckoutStatus {
    QUOTED, PROCESSING, ACTION_REQUIRED, COMPLETED, FAILED, EXPIRED;

    public boolean canTransitionTo(CheckoutStatus next) {
        return switch (this) {
            case QUOTED -> next == PROCESSING || next == EXPIRED;
            case PROCESSING -> next == ACTION_REQUIRED || next == COMPLETED || next == FAILED;
            case ACTION_REQUIRED -> next == PROCESSING || next == COMPLETED || next == FAILED || next == EXPIRED;
            case COMPLETED, FAILED, EXPIRED -> false;
        };
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == EXPIRED;
    }
}
