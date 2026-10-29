package com.commerce.platform.catalog.api;

import java.util.UUID;

public record BrandResponse(UUID id, String name, String slug, boolean active, long productCount) {}
