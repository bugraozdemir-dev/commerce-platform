package com.commerce.platform.orders.api;

import com.commerce.platform.orders.OrderSnapshot;
import com.commerce.platform.shared.PostalAddress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** customerId null: misafir siparişi. paymentDeadline yalnızca ödeme bekleyen siparişte. consent: mesafeli satış onayı kanıtı. */
public record AdminOrderDetail(UUID id, String orderNumber, String status, Instant createdAt, String contactEmail, UUID customerId,
                               PostalAddress shippingAddress, PostalAddress billingAddress, List<AdminOrderItem> items,
                               OrderSnapshot.Shipping shipping, OrderSnapshot.Totals totals, List<OrderSnapshot.Discount> discounts,
                               List<AdminOrderHistory> history, OrderSnapshot.Consent consent, String cancelReason,
                               Instant paymentDeadline, boolean paymentStarted) {}
