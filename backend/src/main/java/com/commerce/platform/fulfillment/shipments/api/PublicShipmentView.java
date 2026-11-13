package com.commerce.platform.fulfillment.shipments.api;

import java.time.Instant;
import java.util.List;

/** Müşteriye gösterilen gönderi: iç durumlar, etiket ve hata bilgisi yok. trackingNumber yalnızca kargo teslim aldıktan sonra dolu. */
public record PublicShipmentView(String status, String carrierCode, String trackingNumber, Instant shippedAt, Instant deliveredAt, List<Line> items) {
    public record Line(String productName, String variantName, int quantity) {}
}
