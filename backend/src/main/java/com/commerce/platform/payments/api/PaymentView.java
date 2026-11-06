package com.commerce.platform.payments.api;

import java.time.Instant;
import java.util.UUID;

/** redirectUrl: yalnızca PENDING ödemede (müşteri sağlayıcı sayfasında tamamlar). retryable: FAILED/CANCELLED ise yeni denemeye izin vardır (süre içinde). */
public record PaymentView(UUID id, String status, long amountMinor, String currency, String redirectUrl, String failureCode,
                          Instant createdAt, boolean retryable) {}
