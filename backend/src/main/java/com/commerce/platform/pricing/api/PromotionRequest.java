package com.commerce.platform.pricing.api;

import com.commerce.platform.pricing.application.PromotionEngine.EffectType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * PERCENT için yalnızca percent (0,01-100; en çok 2 ondalık), AMOUNT için yalnızca amountMinor (kuruş, KDV dahil).
 * couponCode boşsa kampanya otomatiktir; kod oluşturulduktan sonra değişmez. groupCodes boşsa herkese; targets boşsa tüm ürünlere uygulanır.
 * Müşteri başına limit ya da grup kısıtı varsa kampanya giriş gerektirir.
 */
public record PromotionRequest(
    @NotBlank @Size(max = 200) String name,
    @Size(max = 1000) String description,
    @Pattern(regexp = "^[A-Za-z0-9_-]{3,30}$", message = "Kupon kodu harf, rakam, _ ve - içermeli (3-30)") String couponCode,
    boolean active,
    Instant startsAt,
    Instant endsAt,
    @Min(0) @Max(1000) int priority,
    boolean stackable,
    @NotNull EffectType effectType,
    @DecimalMin("0.01") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal percent,
    @Min(1) @Max(1_000_000_000) Long amountMinor,
    @Min(1) @Max(1_000_000_000) Long maxDiscountMinor,
    @Min(0) @Max(1_000_000_000) Long minSubtotalMinor,
    @Min(1) @Max(100_000_000) Integer usageLimitTotal,
    @Min(1) @Max(100_000) Integer usageLimitPerCustomer,
    @Size(max = 20) List<@NotBlank @Size(max = 30) String> groupCodes,
    @Size(max = 100) List<@Valid TargetInput> targets) {}
