package com.commerce.platform.fulfillment.shipments.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.fulfillment.shipments.api.ShipmentView;
import com.commerce.platform.fulfillment.shipments.api.ShippableView;
import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShipmentStore;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShippingProviders;
import com.commerce.platform.orders.OrderFulfillment;
import com.commerce.platform.payments.RefundedQuantities;
import com.commerce.platform.shared.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.regex.Pattern;

/** Gönderi oluşturma ve iptal (ADR-0027). Sağlayıcı çağrısı veritabanı işleminin DIŞINDADIR: Tx1 (kilit, kurallar, kayıt) -> sağlayıcı -> Tx2 (sonuç). */
@Service
public class ShipmentService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentService.class);
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");
    private static final Set<String> SHIPPABLE = Set.of("CONFIRMED", "PROCESSING", "PARTIALLY_FULFILLED");

    public record Line(UUID orderItemId, int quantity) {}

    /** uncertain: sağlayıcıdan yanıt alınamadı (REQUESTED; aynı anahtarla devam edilir). */
    public record Initiated(ShipmentView shipment, boolean created, boolean uncertain) {}

    private record Prepared(ShipmentStore.Row shipment, boolean created, OrderFulfillment.ShippableOrder order) {}

    private record Cancelled(ShipmentStore.Row shipment, boolean changed) {}

    private final ShipmentStore store;
    private final OrderFulfillment orders;
    private final RefundedQuantities refunded;
    private final ShippingProviders providers;
    private final ShipmentLifecycle lifecycle;
    private final AdminAuditService audit;
    private final TransactionTemplate tx;

    ShipmentService(ShipmentStore store, OrderFulfillment orders, RefundedQuantities refunded, ShippingProviders providers,
                    ShipmentLifecycle lifecycle, AdminAuditService audit, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.orders = orders;
        this.refunded = refunded;
        this.providers = providers;
        this.lifecycle = lifecycle;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Initiated create(AdminPrincipal admin, String orderNumber, List<Line> lines, String key) {
        if (key == null || key.isBlank()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key başlığı zorunlu.");
        }
        if (!KEY.matcher(key).matches()) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key 16-64 karakter olmalı (harf, rakam, _ ve -).");
        }
        Prepared prepared = tx.execute(status -> prepare(admin, orderNumber, lines, key));
        ShipmentStore.Row shipment = prepared.shipment();
        if (!"REQUESTED".equals(shipment.status())) {
            return new Initiated(view(shipment), prepared.created(), false);
        }
        ShippingProvider provider = providers.byCode(shipment.provider()).orElseThrow(() -> new IllegalStateException("Sağlayıcı yok: " + shipment.provider()));
        OrderFulfillment.ShippableOrder order = prepared.order();
        Map<UUID, OrderFulfillment.Item> items = ShipmentLifecycle.byId(order);
        List<ShippingProvider.Parcel> parcels = store.items(shipment.id()).stream()
            .map(i -> new ShippingProvider.Parcel(items.get(i.orderItemId()).sku(), items.get(i.orderItemId()).productName(), i.quantity())).toList();
        ShippingProvider.CreateResult result;
        try { // dış çağrı: açık veritabanı işlemi YOK
            result = provider.create(new ShippingProvider.CreateRequest(shipment.id(), order.orderNumber(), shipment.carrierCode(),
                order.shippingAddress(), order.contactEmail(), parcels));
        } catch (ShippingProvider.ProviderUnavailableException e) {
            log.warn("Kargo sağlayıcısı yanıt vermedi (gönderi {}): {}; REQUESTED kalır, aynı anahtarla devam edilir", shipment.id(), e.getMessage());
            ShipmentStore.Row current = store.find(shipment.id()).orElseThrow();
            return new Initiated(view(current), prepared.created(), "REQUESTED".equals(current.status()));
        }
        ShipmentStore.Row settled = tx.execute(status -> settle(shipment, result, order.id()));
        return new Initiated(view(settled), prepared.created(), false);
    }

    public ShipmentView cancel(AdminPrincipal admin, UUID id) {
        Cancelled result = tx.execute(status -> {
            ShipmentStore.Row sh = lifecycle.lock(id);
            if (sh == null) {
                throw ApiException.notFound("Gönderi");
            }
            if ("CANCELLED".equals(sh.status())) {
                return new Cancelled(sh, false);
            }
            if ("IN_TRANSIT".equals(sh.status()) || "DELIVERED".equals(sh.status())) {
                throw ApiException.conflict("SHIPMENT_NOT_CANCELLABLE", "Kargoya teslim edilmiş gönderi iptal edilemez.");
            }
            store.cancel(id, "ADMIN_CANCELLED");
            revertIfIdle(sh.orderId(), admin.getId());
            audit.record(admin, "SHIPMENT_CANCELLED", "SHIPMENT", id.toString(), Map.of("trackingNumber", String.valueOf(sh.trackingNumber())));
            return new Cancelled(store.find(id).orElseThrow(), true);
        });
        ShipmentStore.Row sh = result.shipment();
        if (result.changed() && sh.providerReference() != null) { // en iyi çaba: kayıt zaten iptal edildi
            try {
                providers.byCode(sh.provider()).ifPresent(p -> p.cancel(sh.id(), sh.providerReference()));
            } catch (RuntimeException e) {
                log.warn("Sağlayıcıdaki gönderi iptal edilemedi (gönderi {}); kargo firmasından elle iptal gerekebilir", sh.id(), e);
            }
        }
        return view(sh);
    }

    @Transactional(readOnly = true)
    public List<ShipmentView> listForOrder(String orderNumber) {
        OrderFulfillment.ShippableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        return store.listForOrder(order.id()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public ShippableView shippable(String orderNumber) {
        OrderFulfillment.ShippableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        List<ShippableView.Item> items = quantitiesFor(order);
        String blocked = null;
        if (!SHIPPABLE.contains(order.status())) {
            blocked = "ORDER_NOT_SHIPPABLE";
        } else if (store.hasRequested(order.id())) {
            blocked = "SHIPMENT_IN_PROGRESS";
        } else if (items.stream().noneMatch(i -> i.shippable() > 0)) {
            blocked = "NOTHING_TO_SHIP";
        }
        return new ShippableView(blocked == null, blocked, items);
    }

    /** Gönderilebilir miktarın tek hesabı: sipariş adedi - iade edilen - iptal edilmemiş gönderilerdeki adet (en az 0). */
    private List<ShippableView.Item> quantitiesFor(OrderFulfillment.ShippableOrder order) {
        Map<UUID, Integer> refundedQty = refunded.forOrder(order.id());
        Map<UUID, Integer> active = store.quantities(order.id(), false);
        return order.items().stream().map(i -> {
            int r = refundedQty.getOrDefault(i.id(), 0);
            int a = active.getOrDefault(i.id(), 0);
            return new ShippableView.Item(i.id(), i.sku(), i.productName(), i.variantName(), i.quantity(), r, a, Math.max(i.quantity() - r - a, 0));
        }).toList();
    }

    // ---------- Tx1
    private Prepared prepare(AdminPrincipal admin, String orderNumber, List<Line> lines, String key) {
        OrderFulfillment.ShippableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        store.lockOrder(order.id());
        Optional<ShipmentStore.Row> same = store.findByOrderAndKey(order.id(), key);
        if (same.isPresent()) {
            return new Prepared(same.get(), false, order);
        }
        if (!SHIPPABLE.contains(order.status())) {
            throw ApiException.conflict("ORDER_NOT_SHIPPABLE", "Yalnızca ödemesi alınmış ve iptal edilmemiş sipariş gönderilebilir.");
        }
        if (store.hasRequested(order.id())) {
            throw ApiException.conflict("SHIPMENT_IN_PROGRESS", "Bu sipariş için sonuçlanmamış bir gönderi var. Sonuçlanmasını bekleyin ya da iptal edin.");
        }
        Map<UUID, OrderFulfillment.Item> items = ShipmentLifecycle.byId(order);
        Map<UUID, Integer> shippableByItem = new java.util.HashMap<>();
        quantitiesFor(order).forEach(i -> shippableByItem.put(i.orderItemId(), i.shippable()));
        Set<UUID> seen = new HashSet<>();
        for (Line line : lines) {
            OrderFulfillment.Item item = items.get(line.orderItemId());
            if (item == null) {
                throw ApiException.badRequest("SHIPMENT_LINE_UNKNOWN", "Gönderi kalemi bu siparişe ait değil.");
            }
            if (!seen.add(line.orderItemId())) {
                throw ApiException.badRequest("DUPLICATE_SHIPMENT_LINE", "Aynı kalem istekte birden fazla kez geçiyor.");
            }
            int remaining = shippableByItem.getOrDefault(item.id(), 0);
            if (line.quantity() > remaining) {
                throw ApiException.conflict("SHIPMENT_QUANTITY_EXCEEDED", "Gönderilebilecek en fazla " + Math.max(remaining, 0) + " adet kaldı.");
            }
        }
        orders.markPreparing(order.id(), admin.getId());
        UUID id = store.insert(order.id(), providers.active().code(), order.carrierCode(), key, admin.getId());
        lines.forEach(l -> store.insertItem(id, l.orderItemId(), l.quantity()));
        audit.record(admin, "SHIPMENT_CREATED", "SHIPMENT", id.toString(), Map.of("orderNumber", order.orderNumber(), "lines", lines.size()));
        return new Prepared(store.find(id).orElseThrow(), true, order);
    }

    // ---------- Tx2
    private ShipmentStore.Row settle(ShipmentStore.Row shipment, ShippingProvider.CreateResult result, UUID orderId) {
        store.lockOrder(orderId);
        if (result instanceof ShippingProvider.Created created) {
            store.markCreated(shipment.id(), created.providerReference(), created.trackingNumber(), created.labelUrl());
        } else if (result instanceof ShippingProvider.Rejected rejected && store.cancel(shipment.id(), rejected.code()) == 1) {
            revertIfIdle(orderId, null);
        }
        return store.find(shipment.id()).orElseThrow();
    }

    private void revertIfIdle(UUID orderId, UUID adminId) {
        if (store.countActive(orderId) == 0) {
            orders.revertPreparing(orderId, adminId);
        }
    }

    private ShipmentView view(ShipmentStore.Row r) {
        return new ShipmentView(r.id(), r.status(), r.carrierCode(), r.trackingNumber(), r.labelUrl(), r.failureCode(), r.createdAt(),
            r.shippedAt(), r.deliveredAt(), store.items(r.id()).stream().map(i -> new ShipmentView.Line(i.orderItemId(), i.quantity())).toList());
    }
}
