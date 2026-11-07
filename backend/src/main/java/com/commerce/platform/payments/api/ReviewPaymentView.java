package com.commerce.platform.payments.api;

import java.time.Instant;
import java.util.UUID;

public record ReviewPaymentView(UUID paymentId, String orderNumber, String provider, String status, long amountMinor,
                                long refundedMinor, String reviewReason, Instant createdAt) {}
