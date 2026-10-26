package com.commerce.platform.inventory.api;

import com.commerce.platform.inventory.domain.StockAdjustmentReason;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** delta: + ekler, - düşer (0 olamaz). */
public record StockAdjustmentRequest(
    @NotNull UUID variantId,
    @NotNull UUID warehouseId,
    @Min(-1_000_000) @Max(1_000_000) int delta,
    @NotNull StockAdjustmentReason reason,
    @Size(max = 500) String note) {}
