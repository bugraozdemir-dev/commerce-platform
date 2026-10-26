package com.commerce.platform.inventory.application;

import java.util.UUID;

public record StockAdjustmentResult(UUID inventoryItemId, int onHand, int reserved, int available) {}
