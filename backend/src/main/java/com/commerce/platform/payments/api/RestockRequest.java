package com.commerce.platform.payments.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record RestockRequest(@NotEmpty @Size(max = 50) List<@Valid RestockLineInput> lines) {}
