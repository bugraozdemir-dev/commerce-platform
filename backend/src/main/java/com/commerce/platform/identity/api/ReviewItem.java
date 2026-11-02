package com.commerce.platform.identity.api;

import java.time.Instant;
import java.util.UUID;

public record ReviewItem(UUID id, String status, Instant appliedAt, Instant decidedAt, Instant validUntil,
                         String groupCode, String groupName, UUID customerId, String customerEmail,
                         String customerName, boolean hasDocument) {}
