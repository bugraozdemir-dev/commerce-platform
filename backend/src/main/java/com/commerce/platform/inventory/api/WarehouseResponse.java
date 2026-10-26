package com.commerce.platform.inventory.api;

import java.util.UUID;

public record WarehouseResponse(UUID id, String code, String name, String city, String addressLine, boolean active) {}
