package com.commerce.platform.checkout.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Tutarlar KDV dahil, kuruş. unitPriceMinor: indirim ÖNCESİ birim fiyat; lineTotalMinor = unitPriceMinor * adet - discountMinor.
 * lineTaxMinor, indirimli tutarın içindeki KDV'dir. issue: null | UNAVAILABLE | OUT_OF_STOCK | INSUFFICIENT_STOCK.
 */
public record QuoteLine(UUID variantId, UUID productId, String productName, String productSlug, String sku,
                        String variantName, int quantity, long listUnitPriceMinor, long unitPriceMinor, long discountMinor,
                        long lineTotalMinor, BigDecimal taxRatePercent, long lineTaxMinor, String issue) {}
