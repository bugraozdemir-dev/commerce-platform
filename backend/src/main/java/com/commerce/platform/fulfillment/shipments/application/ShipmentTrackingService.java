package com.commerce.platform.fulfillment.shipments.application;

import com.commerce.platform.fulfillment.shipments.api.PublicShipmentView;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShipmentStore;
import com.commerce.platform.orders.OrderFulfillment;
import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Müşteri/misafir kargo takibi: yalnızca kendi siparişi (sahiplik OrderPayments ile denetlenir; başkasının siparişi 404). */
@Service
@Transactional(readOnly = true)
public class ShipmentTrackingService {

    private static final Set<String> VISIBLE = Set.of("CREATED", "IN_TRANSIT", "DELIVERED");

    private final OrderPayments access;
    private final OrderFulfillment orders;
    private final ShipmentStore store;

    ShipmentTrackingService(OrderPayments access, OrderFulfillment orders, ShipmentStore store) {
        this.access = access;
        this.orders = orders;
        this.store = store;
    }

    public List<PublicShipmentView> forCustomer(UUID customerId, String number) {
        return views(access.forCustomer(customerId, number).orElseThrow(() -> ApiException.notFound("Sipariş")).id());
    }

    public List<PublicShipmentView> forGuest(String number, String token) {
        return views(access.forGuest(number, token).orElseThrow(() -> ApiException.notFound("Sipariş")).id());
    }

    private List<PublicShipmentView> views(UUID orderId) {
        OrderFulfillment.ShippableOrder order = orders.byId(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        Map<UUID, OrderFulfillment.Item> items = ShipmentLifecycle.byId(order);
        List<PublicShipmentView> out = new ArrayList<>();
        for (ShipmentStore.Row s : store.listForOrder(orderId)) {
            if (!VISIBLE.contains(s.status())) {
                continue;
            }
            boolean handedOver = "IN_TRANSIT".equals(s.status()) || "DELIVERED".equals(s.status());
            List<PublicShipmentView.Line> lines = store.items(s.id()).stream()
                .map(i -> new PublicShipmentView.Line(items.get(i.orderItemId()).productName(), items.get(i.orderItemId()).variantName(), i.quantity())).toList();
            out.add(new PublicShipmentView(s.status(), s.carrierCode(), handedOver ? s.trackingNumber() : null, s.shippedAt(), s.deliveredAt(), lines));
        }
        Collections.reverse(out); // eskiden yeniye
        return out;
    }
}
