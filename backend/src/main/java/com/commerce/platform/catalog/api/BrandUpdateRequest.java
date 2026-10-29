package com.commerce.platform.catalog.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BrandUpdateRequest(@NotBlank @Size(max = 200) String name, boolean active) {}
