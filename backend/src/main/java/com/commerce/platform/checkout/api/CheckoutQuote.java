package com.commerce.platform.checkout.api;

import java.util.List;

/** Oturumda saklanan teklif anlık görüntüsü. */
public record CheckoutQuote(List<QuoteLine> lines, QuoteShipping shipping, QuoteTotals totals, List<AppliedDiscount> discounts) {}
