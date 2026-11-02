package com.commerce.platform.identity.api;

import java.util.UUID;

public record GroupAdminResponse(UUID id, String code, String name, String description, int validityDays, boolean active) {}
