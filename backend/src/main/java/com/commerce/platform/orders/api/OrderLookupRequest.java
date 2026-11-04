package com.commerce.platform.orders.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OrderLookupRequest(@NotBlank @Size(max = 40) String orderNumber, @NotBlank @Size(max = 100) String token) {}
