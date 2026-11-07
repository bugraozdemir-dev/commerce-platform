package com.commerce.platform.orders.application;

import com.commerce.platform.orders.OrderSnapshot;
import com.commerce.platform.orders.api.AdminOrderDetail;
import com.commerce.platform.orders.api.AdminOrderHistory;
import com.commerce.platform.orders.api.AdminOrderItem;
import com.commerce.platform.orders.api.AdminOrderSummary;
import com.commerce.platform.orders.infrastructure.OrderStore;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PageResponse;
import com.commerce.platform.shared.PostalAddress;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Yönetici sipariş okuma (3f). Yetki kontrolü denetleyicidedir. */
@Service
public class AdminOrderService {

    private static final Set<String> STATUSES = Set.of("PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "PARTIALLY_FULFILLED",
        "FULFILLED", "CANCELLED", "COMPLETED");
    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {};
    private static final TypeReference<List<OrderSnapshot.Tax>> TAXES = new TypeReference<>() {};

    private final OrderStore store;
    private final ObjectMapper mapper;

    AdminOrderService(OrderStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminOrderSummary> list(String status, String q, int page, int size) {
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (filter != null && !STATUSES.contains(filter)) {
            throw ApiException.badRequest("INVALID_STATUS", "Geçersiz durum filtresi.");
        }
        String pattern = likePattern(q);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<AdminOrderSummary> items = store.adminSummaries(filter, pattern, safeSize, safePage * safeSize).stream()
            .map(r -> new AdminOrderSummary(r.orderNumber(), r.status(), r.createdAt(), r.contactEmail(), r.totalMinor(),
                r.currency(), r.itemCount(), r.registered())).toList();
        long total = store.countAdmin(filter, pattern);
        return new PageResponse<>(items, safePage, safeSize, total, (int) Math.ceil(total / (double) safeSize));
    }

    @Transactional(readOnly = true)
    public AdminOrderDetail detail(String number) {
        if (!OrderNumbers.isValid(number)) {
            throw ApiException.notFound("Sipariş");
        }
        OrderStore.Row r = store.findByNumber(number).orElseThrow(() -> ApiException.notFound("Sipariş"));
        try {
            List<AdminOrderItem> items = new ArrayList<>();
            for (OrderStore.AdminItemRow a : store.adminItems(r.id())) {
                OrderStore.ItemRow i = a.item();
                items.add(new AdminOrderItem(a.id(), i.variantId(), i.sku(), i.productName(), i.variantName(),
                    mapper.readValue(i.attributes(), ATTRIBUTES), i.quantity(), i.listUnitPriceMinor(), i.unitPriceMinor(),
                    i.discountMinor(), i.lineTotalMinor(), i.taxRate(), i.lineTaxMinor()));
            }
            OrderSnapshot.Shipping shipping = new OrderSnapshot.Shipping(r.shippingCode(), r.shippingName(), r.carrierCode(),
                r.shippingMinor(), r.shippingTaxRate(), r.shippingTaxMinor(), r.daysMin(), r.daysMax());
            OrderSnapshot.Totals totals = new OrderSnapshot.Totals(r.itemsSubtotalMinor(), r.discountMinor(), r.shippingMinor(),
                r.totalMinor(), r.taxIncludedMinor(), mapper.readValue(r.taxBreakdown(), TAXES), r.currency());
            List<AdminOrderHistory> history = store.history(r.id()).stream()
                .map(h -> new AdminOrderHistory(h.fromStatus(), h.toStatus(), h.reason(), h.actorType(), h.actorId(), h.createdAt())).toList();
            OrderStore.ExtraRow extra = store.extra(r.id()).orElseThrow();
            boolean pending = "PENDING_PAYMENT".equals(r.status());
            return new AdminOrderDetail(r.id(), r.orderNumber(), r.status(), r.createdAt(), r.contactEmail(), r.customerId(),
                mapper.readValue(r.shippingAddress(), PostalAddress.class), mapper.readValue(r.billingAddress(), PostalAddress.class),
                items, shipping, totals, store.discounts(r.id()), history,
                new OrderSnapshot.Consent(extra.distanceSalesVersion(), extra.distanceSalesAcceptedAt(), extra.consentIp()),
                extra.cancelReason(), pending ? r.reservationExpiresAt() : null, r.paymentStartedAt() != null);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sipariş verisi okunamadı", e);
        }
    }

    /** Arama metni: LIKE özel karakterleri (%, _, \) kaçırılır; "%" aratmak her şeyi getirmez. */
    private static String likePattern(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.length() > 100) {
            trimmed = trimmed.substring(0, 100);
        }
        return "%" + trimmed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
