package com.commerce.platform.checkout.api;

import com.commerce.platform.shared.PostalAddress;
import java.time.Instant;
import java.util.UUID;

public record SessionResponse(UUID id, String status, String contactEmail, PostalAddress shippingAddress,
                              PostalAddress billingAddress, String shippingMethodCode, CheckoutQuote quote,
                              Instant expiresAt, Instant createdAt) {}
