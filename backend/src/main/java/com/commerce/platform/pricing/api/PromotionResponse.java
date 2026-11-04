package com.commerce.platform.pricing.api;

import com.commerce.platform.pricing.application.PromotionEngine.EffectType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** state: ACTIVE | SCHEDULED | ENDED | INACTIVE. usageCount: iptal edilmemiş siparişlerdeki kullanım. */
public record PromotionResponse(UUID id, String name, String description, String couponCode, boolean active, String state,
                                Instant startsAt, Instant endsAt, int priority, boolean stackable, EffectType effectType,
                                BigDecimal percent, Long amountMinor, Long maxDiscountMinor, Long minSubtotalMinor,
                                Integer usageLimitTotal, Integer usageLimitPerCustomer, List<String> groupCodes,
                                List<TargetInput> targets, long usageCount, Instant createdAt) {}
