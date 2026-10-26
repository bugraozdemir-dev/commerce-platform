package com.commerce.platform.catalog.api;

import java.util.UUID;

public record CategoryResponse(UUID id, String name, String slug, UUID parentId, int sortOrder, boolean active) {}
