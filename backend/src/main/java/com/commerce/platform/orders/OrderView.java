package com.commerce.platform.orders;

import com.commerce.platform.shared.PostalAddress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** paymentDeadline: ödeme bekleyen siparişte rezervasyonun bitişi (aksi hâlde null). cancellable: müşteri şu an iptal edebilir mi. */
public record OrderView(UUID id, String orderNumber, String status, Instant createdAt, String contactEmail,
                        PostalAddress shippingAddress, PostalAddress billingAddress, List<OrderSnapshot.Item> items,
                        OrderSnapshot.Shipping shipping, OrderSnapshot.Totals totals, List<OrderSnapshot.Discount> discounts,
                        Instant paymentDeadline, boolean cancellable) {}
