package com.commerce.platform.cart.api;

import java.util.List;

/** subtotalMinor: UNAVAILABLE satırlar hariç toplam. Kargo, indirim ve vergi dökümü checkout'ta (Faz 3). */
public record CartResponse(List<CartLine> items, int itemCount, long subtotalMinor, String currency, boolean hasIssues) {
    public static CartResponse empty() {
        return new CartResponse(List.of(), 0, 0, "TRY", false);
    }
}
