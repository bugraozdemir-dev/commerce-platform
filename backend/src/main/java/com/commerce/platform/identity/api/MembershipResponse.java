package com.commerce.platform.identity.api;

import java.time.Instant;
import java.util.UUID;

/** status: PENDING | APPROVED | REJECTED | REVOKED | EXPIRED | WITHDRAWN (süresi dolan onaylı üyelik EXPIRED görünür). */
public record MembershipResponse(UUID id, String groupCode, String groupName, String status, Instant appliedAt,
                                 Instant validUntil, Instant decidedAt, String rejectionReason) {}
