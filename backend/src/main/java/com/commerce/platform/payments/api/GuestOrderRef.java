package com.commerce.platform.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GuestOrderRef(@NotBlank @Size(max = 40) String orderNumber, @NotBlank @Size(max = 100) String token) {}
