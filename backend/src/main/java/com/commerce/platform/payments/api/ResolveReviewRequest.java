package com.commerce.platform.payments.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveReviewRequest(@NotBlank @Size(max = 500) String note) {}
