package com.commerce.platform.catalog.api;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Map;

/** Fiyatlar KDV dahil, kuruş (minor unit) cinsindendir. */
public record VariantRequest(
    @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$", message = "SKU harf, rakam, nokta, alt çizgi ve tire içerebilir (en çok 64)") String sku,
    @NotBlank @Size(max = 200) String name,
    @Size(max = 20) Map<@NotBlank @Size(max = 50) String, @NotBlank @Size(max = 100) String> attributes,
    @Min(0) long priceMinor,
    @Min(0) Long compareAtPriceMinor,
    @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal taxRatePercent,
    @Size(max = 64) String barcode,
    @Min(0) Integer weightGrams) {}
