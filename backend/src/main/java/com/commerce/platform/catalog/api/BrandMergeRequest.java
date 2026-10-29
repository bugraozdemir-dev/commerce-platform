package com.commerce.platform.catalog.api;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record BrandMergeRequest(@NotNull UUID targetId) {}
