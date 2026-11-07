package com.commerce.platform.payments.api;

import jakarta.validation.constraints.Size;

public record CancelAndRefundRequest(@Size(max = 500) String note) {}
