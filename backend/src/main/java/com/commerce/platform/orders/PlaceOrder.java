package com.commerce.platform.orders;

import com.commerce.platform.shared.PostalAddress;
import java.util.List;
import java.util.UUID;

/** Checkout'un siparişe aktardığı anlık görüntü. customerId null ise misafir siparişidir. */
public record PlaceOrder(UUID checkoutSessionId, UUID customerId, String contactEmail, PostalAddress shippingAddress,
                         PostalAddress billingAddress, OrderSnapshot.Shipping shipping, List<OrderSnapshot.Item> items,
                         OrderSnapshot.Totals totals, List<OrderSnapshot.Discount> discounts, OrderSnapshot.Consent consent) {}
