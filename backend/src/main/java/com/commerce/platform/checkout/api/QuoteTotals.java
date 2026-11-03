package com.commerce.platform.checkout.api;

import java.util.List;

/** total = itemsSubtotal - discount + shipping. taxIncludedMinor, toplamın İÇİNDEKİ KDV'dir (eklenmez). */
public record QuoteTotals(long itemsSubtotalMinor, long discountMinor, long shippingMinor, long totalMinor,
                          long taxIncludedMinor, List<TaxLine> taxBreakdown, String currency) {}
