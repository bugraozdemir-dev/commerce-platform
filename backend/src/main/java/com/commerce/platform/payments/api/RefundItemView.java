package com.commerce.platform.payments.api;

import java.util.UUID;

public record RefundItemView(UUID orderItemId, int quantity, long amountMinor, int restockedQuantity) {}
