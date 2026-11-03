package com.commerce.platform.checkout.api;

import java.math.BigDecimal;

public record TaxLine(BigDecimal ratePercent, long taxMinor) {}
