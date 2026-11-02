package com.commerce.platform.identity.api;

import java.time.Instant;
import java.util.UUID;

public record DecisionResponse(UUID id, String status, Instant validUntil) {}
