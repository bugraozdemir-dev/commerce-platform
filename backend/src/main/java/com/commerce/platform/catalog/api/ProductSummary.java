package com.commerce.platform.catalog.api;

import java.time.Instant;
import java.util.UUID;

public record ProductSummary(UUID id, String name, String slug, String brand, String status, Instant createdAt) {}
