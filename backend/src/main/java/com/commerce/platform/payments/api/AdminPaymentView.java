package com.commerce.platform.payments.api;

import java.time.Instant;
import java.util.UUID;

public record AdminPaymentView(UUID id, String provider, String status, long amountMinor, long refundedMinor, long refundPendingMinor,
                               String currency, String providerReference, String failureCode, boolean needsReview, String reviewReason,
                               Instant createdAt) {}
