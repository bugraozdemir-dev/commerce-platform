package com.commerce.platform.fulfillment.shipments.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ShipmentLineInput(@NotNull UUID orderItemId, @Min(1) @Max(99) int quantity) {}
