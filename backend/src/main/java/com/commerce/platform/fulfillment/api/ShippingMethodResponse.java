package com.commerce.platform.fulfillment.api;

import java.math.BigDecimal;
import java.util.UUID;

public record ShippingMethodResponse(UUID id, String code, String name, String carrierCode, long baseFeeMinor,
                                     Long freeThresholdMinor, BigDecimal taxRatePercent, String currency,
                                     int estimatedDaysMin, int estimatedDaysMax, int sortOrder, boolean active,
                                     boolean defaultMethod) {}
