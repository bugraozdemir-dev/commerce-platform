package com.commerce.platform.orders.api;

import java.time.Instant;

public record OrderSummary(String orderNumber, String status, Instant createdAt, long totalMinor, String currency, long itemCount) {}
