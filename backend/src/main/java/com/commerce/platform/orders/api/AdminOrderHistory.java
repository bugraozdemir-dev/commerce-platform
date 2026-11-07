package com.commerce.platform.orders.api;

import java.time.Instant;
import java.util.UUID;

public record AdminOrderHistory(String fromStatus, String toStatus, String reason, String actorType, UUID actorId, Instant createdAt) {}
