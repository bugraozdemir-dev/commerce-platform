package com.commerce.platform.inventory.application;

import java.util.UUID;

public record StockLevel(UUID warehouseId, String warehouseCode, String warehouseName,
                         int onHand, int reserved, int available) {}
