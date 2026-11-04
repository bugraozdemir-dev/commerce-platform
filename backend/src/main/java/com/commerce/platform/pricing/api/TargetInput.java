package com.commerce.platform.pricing.api;

import com.commerce.platform.pricing.application.PromotionEngine.TargetType;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record TargetInput(@NotNull TargetType type, @NotNull UUID id) {}
