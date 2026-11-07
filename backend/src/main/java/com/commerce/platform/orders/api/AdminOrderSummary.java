package com.commerce.platform.orders.api;

import java.time.Instant;

public record AdminOrderSummary(String orderNumber, String status, Instant createdAt, String contactEmail, long totalMinor,
                                String currency, long itemCount, boolean registered) {}
