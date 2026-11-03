package com.commerce.platform.fulfillment.api;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Tutarlar KDV dahil, kuruş cinsindendir. Güncellemede code yok sayılır (değişmez). freeThresholdMinor null: ücretsiz kargo yok.
 * defaultMethod true ise bu yöntem varsayılan olur (eskisinin bayrağı kalkar); varsayılan yöntem aktif olmalı.
 */
public record ShippingMethodRequest(
    @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,30}$", message = "Kod büyük harf, rakam ve _ içermeli (2-30)") String code,
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,30}$", message = "Firma kodu büyük harf, rakam ve _ içermeli (2-30)") String carrierCode,
    @Min(0) @Max(100_000_000) long baseFeeMinor,
    @Min(1) @Max(1_000_000_000) Long freeThresholdMinor,
    @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal taxRatePercent,
    @Min(1) @Max(60) int estimatedDaysMin,
    @Min(1) @Max(60) int estimatedDaysMax,
    @Min(0) @Max(100000) int sortOrder,
    boolean active,
    boolean defaultMethod) {}
