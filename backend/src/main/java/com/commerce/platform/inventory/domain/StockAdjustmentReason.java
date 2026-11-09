package com.commerce.platform.inventory.domain;

public enum StockAdjustmentReason {
    INITIAL_STOCK(true, false),
    RECEIVED(true, false),
    FOUND(true, false),
    RETURNED(true, false),
    SHIPPED(false, false),
    CORRECTION(true, true),
    DAMAGED(false, true),
    LOST(false, true);

    private final boolean increases;
    private final boolean decreases;

    StockAdjustmentReason(boolean increases, boolean decreases) {
        this.increases = increases;
        this.decreases = decreases;
    }

    /** Bu neden, verilen yönde (artış/düşüş) bir değişim için kullanılabilir mi? */
    public boolean allows(int delta) {
        return delta > 0 ? increases : decreases;
    }
}
