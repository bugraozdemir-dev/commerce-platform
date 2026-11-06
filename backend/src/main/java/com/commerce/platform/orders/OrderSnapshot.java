package com.commerce.platform.orders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Siparişin kopyası olan değer tipleri. Tutarlar KDV dahil, kuruş cinsindendir. */
public final class OrderSnapshot {

    private OrderSnapshot() {}

    /** unitPriceMinor: indirim ÖNCESİ birim fiyat; lineTotalMinor = unitPriceMinor * adet - discountMinor. */
    public record Item(UUID variantId, UUID productId, String productName, String variantName, String sku,
                       Map<String, String> attributes, int quantity, long listUnitPriceMinor, long unitPriceMinor,
                       long discountMinor, long lineTotalMinor, BigDecimal taxRatePercent, long lineTaxMinor) {}

    public record Shipping(String code, String name, String carrierCode, long feeMinor, BigDecimal taxRatePercent,
                           long taxMinor, int estimatedDaysMin, int estimatedDaysMax) {}

    public record Tax(BigDecimal ratePercent, long taxMinor) {}

    /** Siparişe uygulanan kampanya ve getirdiği toplam indirim. */
    public record Discount(UUID promotionId, String name, String couponCode, long discountMinor) {}

    /** total = itemsSubtotal - discount + shipping. taxIncludedMinor toplamın İÇİNDEKİ KDV'dir. */
    public record Totals(long itemsSubtotalMinor, long discountMinor, long shippingMinor, long totalMinor,
                         long taxIncludedMinor, List<Tax> taxBreakdown, String currency) {}

    /** Mesafeli satış onayı kanıtı (sürüm, zaman, IP). Eski kayıtlarda boş olabilir. */
    public record Consent(String distanceSalesVersion, Instant acceptedAt, String ip) {}
}
