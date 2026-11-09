package com.commerce.platform.fulfillment.shipments.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateShipmentRequest(@NotEmpty @Size(max = 100) List<@Valid ShipmentLineInput> lines) {}
