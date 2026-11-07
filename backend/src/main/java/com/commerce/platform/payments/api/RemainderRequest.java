package com.commerce.platform.payments.api;

import com.commerce.platform.payments.domain.RefundReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RemainderRequest(@NotNull RefundReason reason, @Size(max = 500) String note) {}
