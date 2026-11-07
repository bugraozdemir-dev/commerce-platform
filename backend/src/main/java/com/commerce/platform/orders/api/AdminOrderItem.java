package com.commerce.platform.orders.api;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** id: iade isteklerinde kullanılan sipariş kalemi kimliği. unitPriceMinor indirim ÖNCESİ birim fiyattır. */
public record AdminOrderItem(UUID id, UUID variantId, String sku, String productName, String variantName, Map<String, String> attributes,
                             int quantity, long listUnitPriceMinor, long unitPriceMinor, long discountMinor, long lineTotalMinor,
                             BigDecimal taxRatePercent, long lineTaxMinor) {}
