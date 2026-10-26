package com.commerce.platform.catalog.api;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record VariantResponse(UUID id, UUID productId, String sku, String name, Map<String, String> attributes,
                              long priceMinor, Long compareAtPriceMinor, String currency, BigDecimal taxRatePercent,
                              String barcode, Integer weightGrams, String status) {}
