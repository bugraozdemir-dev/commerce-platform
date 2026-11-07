package com.commerce.platform.payments.api;

public record CancelAndRefundView(String orderStatus, RefundView refund) {}
