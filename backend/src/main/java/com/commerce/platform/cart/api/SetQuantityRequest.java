package com.commerce.platform.cart.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record SetQuantityRequest(@Min(1) @Max(99) int quantity) {}
