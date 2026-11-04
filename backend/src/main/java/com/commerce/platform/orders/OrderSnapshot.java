package com.commerce.platform.orders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Siparişin kopyası olan değer tipleri. Tutarlar KDV dahil, kuruş cinsindendir. */
public final class OrderSnapshot {

    private OrderSnapshot() {}

    public record Item(UUID variantId, UUID productId, String productName, String variantName, String sku,
                       Map<String, String> attributes, int quantity, long listUnitPriceMinor, long unitPriceMinor,
                       long lineTotalMinor, BigDecimal taxRatePercent, long lineTaxMinor) {}

    public record Shipping(String code, String name, String carrierCode, long feeMinor, BigDecimal taxRatePercent,
                           long taxMinor, int estimatedDaysMin, int estimatedDaysMax) {}

    public record Tax(BigDecimal ratePercent, long taxMinor) {}

    /** total = itemsSubtotal - discount + shipping. taxIncludedMinor toplamın İÇİNDEKİ KDV'dir. */
    public record Totals(long itemsSubtotalMinor, long discountMinor, long shippingMinor, long totalMinor,
                         long taxIncludedMinor, List<Tax> taxBreakdown, String currency) {}
}
