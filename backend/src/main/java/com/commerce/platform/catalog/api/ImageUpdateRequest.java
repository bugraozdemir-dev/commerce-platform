package com.commerce.platform.catalog.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record ImageUpdateRequest(@Size(max = 300) String altText, @Min(0) @Max(10000) int sortOrder) {}
