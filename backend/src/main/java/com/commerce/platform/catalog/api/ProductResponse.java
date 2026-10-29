package com.commerce.platform.catalog.api;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record ProductResponse(UUID id, String name, String slug, String description, UUID brandId, String brandName, String status,
                              Set<UUID> categoryIds, List<VariantResponse> variants, Instant createdAt) {}
