package com.commerce.platform.fulfillment.shipments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GuestRef(@NotBlank @Size(max = 40) String orderNumber, @NotBlank @Size(max = 100) String token) {}
