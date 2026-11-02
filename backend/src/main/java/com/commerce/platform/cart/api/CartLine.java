package com.commerce.platform.cart.api;

import java.util.Map;
import java.util.UUID;

/** issue: null | UNAVAILABLE (satışta değil) | OUT_OF_STOCK | INSUFFICIENT_STOCK (miktar stoktan fazla). Tutarlar kuruş, KDV dahil. */
public record CartLine(UUID variantId, UUID productId, String productName, String productSlug, String sku,
                       String variantName, Map<String, String> attributes, int quantity, long unitPriceMinor,
                       long lineTotalMinor, int availableQuantity, String issue) {}
