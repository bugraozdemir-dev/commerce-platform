package com.commerce.platform.orders;

import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.orders.application.OrderNumbers;
import com.commerce.platform.orders.domain.OrderStatus;
import com.commerce.platform.orders.infrastructure.OrderStore;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PostalAddress;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Gönderi modülünün sipariş tarafı (ADR-0027). Durum geçişleri sipariş satırı kilitliyken, koşullu ve geçmişe yazılarak yapılır. */
@Service
public class OrderFulfillment {

    public record Item(UUID id, UUID variantId, String sku, String productName, String variantName, int quantity) {}

    public record ShippableOrder(UUID id, String orderNumber, String status, String contactEmail, String carrierCode,
                                 PostalAddress shippingAddress, List<Item> items) {}

    private final OrderStore store;
    private final EmailOutbox emails;
    private final ObjectMapper mapper;

    OrderFulfillment(OrderStore store, EmailOutbox emails, ObjectMapper mapper) {
        this.store = store;
        this.emails = emails;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Optional<ShippableOrder> forAdmin(String number) {
        return OrderNumbers.isValid(number) ? store.findByNumber(number).map(this::toShippable) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public Optional<ShippableOrder> byId(UUID id) {
        return store.findById(id).map(this::toShippable);
    }

    /** CONFIRMED -> PROCESSING (zaten hazırlanıyor/kısmen gönderilmişse değişiklik yok). Diğer durumlarda 409. */
    @Transactional
    public void markPreparing(UUID orderId, UUID adminId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        switch (row.status()) {
            case "CONFIRMED" -> move(row, "CONFIRMED", "PROCESSING", "SHIPMENT_REQUESTED", adminId);
            case "PROCESSING", "PARTIALLY_FULFILLED" -> { /* zaten hazırlanıyor */ }
            default -> throw ApiException.conflict("ORDER_NOT_SHIPPABLE", "Bu sipariş şu an gönderilemez.");
        }
    }

    /** Hazırlanan tüm gönderiler iptal olunca PROCESSING -> CONFIRMED. Başka durumda sessizce hiçbir şey yapmaz. */
    @Transactional
    public void revertPreparing(UUID orderId, UUID adminId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if ("PROCESSING".equals(row.status())) {
            move(row, "PROCESSING", "CONFIRMED", "SHIPMENT_CANCELLED", adminId);
        }
    }

    /** Kargo teslim aldı: PROCESSING -> PARTIALLY_FULFILLED | FULFILLED; kısmen gönderilmişse ve artık hepsi gittiyse FULFILLED. Müşteriye e-posta. */
    @Transactional
    public void markHandedOver(UUID orderId, boolean all, String carrierCode, String trackingNumber) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        String status = row.status();
        if ("CONFIRMED".equals(status)) {
            move(row, "CONFIRMED", "PROCESSING", "SHIPMENT_REQUESTED", null);
            status = "PROCESSING";
        }
        String target = "PROCESSING".equals(status) ? (all ? "FULFILLED" : "PARTIALLY_FULFILLED")
            : "PARTIALLY_FULFILLED".equals(status) && all ? "FULFILLED" : null;
        if (target != null) {
            move(row, status, target, "SHIPMENT_HANDED_OVER", null);
        }
        emails.enqueue(row.contactEmail(), "Siparişiniz kargoya verildi: " + row.orderNumber(),
            "Merhaba,\n\n" + row.orderNumber() + " numaralı siparişiniz (" + (all ? "tamamı" : "bir kısmı") + ") kargoya verildi.\n"
                + "Kargo firması: " + carrierCode + (trackingNumber == null ? "" : "\nTakip numarası: " + trackingNumber));
    }

    /** Tüm gönderiler teslim edildi: FULFILLED -> COMPLETED (başka durumda değişiklik yok). */
    @Transactional
    public void markDelivered(UUID orderId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if ("FULFILLED".equals(row.status())) {
            move(row, "FULFILLED", "COMPLETED", "ALL_DELIVERED", null);
            emails.enqueue(row.contactEmail(), "Siparişiniz teslim edildi: " + row.orderNumber(),
                "Merhaba,\n\n" + row.orderNumber() + " numaralı siparişiniz teslim edildi. Bizi tercih ettiğiniz için teşekkür ederiz.");
        }
    }

    private void move(OrderStore.Row row, String from, String to, String reason, UUID adminId) {
        if (!OrderStatus.valueOf(from).canTransitionTo(OrderStatus.valueOf(to))) {
            throw new IllegalStateException("Geçersiz sipariş geçişi: " + from + " -> " + to);
        }
        if (store.transition(row.id(), from, to) != 1) {
            throw new IllegalStateException("Sipariş satırı kilitliyken durum güncellenemedi (tutarsızlık)");
        }
        store.addHistory(row.id(), from, to, reason, adminId == null ? "SYSTEM" : "ADMIN", adminId);
    }

    private ShippableOrder toShippable(OrderStore.Row r) {
        try {
            List<Item> items = store.itemRefs(r.id()).stream()
                .map(i -> new Item(i.id(), i.variantId(), i.sku(), i.productName(), i.variantName(), i.quantity())).toList();
            return new ShippableOrder(r.id(), r.orderNumber(), r.status(), r.contactEmail(), r.carrierCode(),
                mapper.readValue(r.shippingAddress(), PostalAddress.class), items);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sipariş adresi okunamadı", e);
        }
    }
}
