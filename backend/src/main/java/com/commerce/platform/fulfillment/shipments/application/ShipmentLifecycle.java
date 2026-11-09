package com.commerce.platform.fulfillment.shipments.application;

import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShipmentStore;
import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.orders.OrderFulfillment;
import com.commerce.platform.payments.RefundedQuantities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Kargo olaylarını uygular (ADR-0027). Çağıranın açık işleminde çalışır; kilit sırası: siparişin advisory kilidi, gönderi satırı, sipariş/rezervasyon. */
@Component
class ShipmentLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ShipmentLifecycle.class);

    private final ShipmentStore store;
    private final OrderFulfillment orders;
    private final RefundedQuantities refunded;
    private final StockReservations stock;

    ShipmentLifecycle(ShipmentStore store, OrderFulfillment orders, RefundedQuantities refunded, StockReservations stock) {
        this.store = store;
        this.orders = orders;
        this.refunded = refunded;
        this.stock = stock;
    }

    /** Siparişin kilidini, sonra gönderi satırının kilidini alır. */
    ShipmentStore.Row lock(UUID shipmentId) {
        ShipmentStore.Row peek = store.find(shipmentId).orElse(null);
        if (peek == null) {
            return null;
        }
        store.lockOrder(peek.orderId());
        return store.findForUpdate(shipmentId).orElse(null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    String apply(String providerCode, ShippingProvider.WebhookEvent event) {
        ShipmentStore.Row shipment = lock(event.shipmentId());
        if (shipment == null || !shipment.provider().equals(providerCode)) {
            log.warn("Bilinmeyen gönderi için kargo olayı alındı (olay {})", event.eventId());
            return "UNKNOWN_SHIPMENT";
        }
        return event.type() == ShippingProvider.EventType.PICKED_UP
            ? handOver(shipment, event.trackingNumber())
            : deliver(shipment, event.trackingNumber());
    }

    private String handOver(ShipmentStore.Row sh, String tracking) {
        switch (sh.status()) {
            case "CANCELLED" -> {
                log.warn("İptal edilmiş gönderiye 'teslim alındı' olayı geldi (gönderi {}): kargo firmasıyla kontrol edin", sh.id());
                return "IGNORED_CANCELLED";
            }
            case "IN_TRANSIT", "DELIVERED" -> {
                return "ALREADY_APPLIED";
            }
            case "REQUESTED" -> store.markCreated(sh.id(), null, tracking, null); // oluşturma yanıtı kaybolmuştu
            default -> { /* CREATED */ }
        }
        OrderFulfillment.ShippableOrder order = orders.byId(sh.orderId()).orElseThrow();
        Map<UUID, OrderFulfillment.Item> items = byId(order);
        for (ShipmentStore.ItemRow line : store.items(sh.id())) {
            stock.consume(order.id(), items.get(line.orderItemId()).variantId(), line.quantity()); // yetmezse 409: tüm işlem geri alınır, kargo yeniden dener
        }
        store.markInTransit(sh.id());
        boolean all = fullyHandedOver(order);
        orders.markHandedOver(order.id(), all, sh.carrierCode(), tracking != null ? tracking : store.find(sh.id()).orElseThrow().trackingNumber());
        if (all) {
            stock.releaseRemainder(order.id());
        }
        return "APPLIED";
    }

    private String deliver(ShipmentStore.Row sh, String tracking) {
        if ("CANCELLED".equals(sh.status())) {
            return "IGNORED_CANCELLED";
        }
        if ("DELIVERED".equals(sh.status())) {
            return "ALREADY_APPLIED";
        }
        if ("REQUESTED".equals(sh.status()) || "CREATED".equals(sh.status())) {
            handOver(sh, tracking); // 'teslim alındı' olayı kaybolmuş olabilir: önce teslim alınmış say
        }
        store.markDelivered(sh.id());
        OrderFulfillment.ShippableOrder order = orders.byId(sh.orderId()).orElseThrow();
        if (store.countNotDelivered(order.id()) == 0 && fullyHandedOver(order)) {
            orders.markDelivered(order.id());
        }
        return "APPLIED";
    }

    /** Her kalem için: kargoya teslim edilen >= sipariş adedi - iade edilen. */
    boolean fullyHandedOver(OrderFulfillment.ShippableOrder order) {
        Map<UUID, Integer> shipped = store.quantities(order.id(), true);
        Map<UUID, Integer> refundedQty = refunded.forOrder(order.id());
        return order.items().stream().allMatch(i -> shipped.getOrDefault(i.id(), 0) >= i.quantity() - refundedQty.getOrDefault(i.id(), 0));
    }

    static Map<UUID, OrderFulfillment.Item> byId(OrderFulfillment.ShippableOrder order) {
        Map<UUID, OrderFulfillment.Item> out = new java.util.HashMap<>();
        order.items().forEach(i -> out.put(i.id(), i));
        return out;
    }

    Optional<ShipmentStore.Row> find(UUID id) {
        return store.find(id);
    }
}
