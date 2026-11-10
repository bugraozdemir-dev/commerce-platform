package com.commerce.platform.catalog.api;

import java.util.UUID;

public record ImageView(UUID id, UUID productId, UUID variantId, String altText, int sortOrder, String url) {}
