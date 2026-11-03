package com.commerce.platform.checkout.api;

import java.math.BigDecimal;

public record QuoteShipping(String code, String name, String carrierCode, long feeMinor, boolean free,
                            BigDecimal taxRatePercent, long taxMinor, int estimatedDaysMin, int estimatedDaysMax) {}
