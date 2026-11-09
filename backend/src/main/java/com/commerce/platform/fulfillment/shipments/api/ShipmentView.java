package com.commerce.platform.fulfillment.shipments.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** status: REQUESTED (sağlayıcı yanıtı bekleniyor/alınamadı) | CREATED | IN_TRANSIT | DELIVERED | CANCELLED. */
public record ShipmentView(UUID id, String status, String carrierCode, String trackingNumber, String labelUrl, String failureCode,
                           Instant createdAt, Instant shippedAt, Instant deliveredAt, List<Line> items) {
    public record Line(UUID orderItemId, int quantity) {}
}
