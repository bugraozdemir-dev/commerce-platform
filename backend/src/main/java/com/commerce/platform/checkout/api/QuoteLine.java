package com.commerce.platform.checkout.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Tutarlar KDV dahil, kuruş. issue: null | UNAVAILABLE | OUT_OF_STOCK | INSUFFICIENT_STOCK (saklanan oturumlarda hep null). */
public record QuoteLine(UUID variantId, UUID productId, String productName, String productSlug, String sku,
                        String variantName, int quantity, long listUnitPriceMinor, long unitPriceMinor,
                        long lineTotalMinor, BigDecimal taxRatePercent, long lineTaxMinor, String issue) {}
