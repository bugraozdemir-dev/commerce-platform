package com.commerce.platform.fulfillment.shipments.api;

import java.util.List;
import java.util.UUID;

/** blockedReason: null (gönderi oluşturulabilir) | ORDER_NOT_SHIPPABLE | SHIPMENT_IN_PROGRESS | NOTHING_TO_SHIP. shippable = ordered - refunded - inShipments (en az 0). */
public record ShippableView(boolean canCreate, String blockedReason, List<Item> items) {
    public record Item(UUID orderItemId, String sku, String productName, String variantName, int ordered, int refunded, int inShipments, int shippable) {}
}
