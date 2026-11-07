package com.commerce.platform.payments.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record RefundLineInput(@NotNull UUID orderItemId, @Min(1) @Max(99) int quantity) {}
