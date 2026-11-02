package com.commerce.platform.identity.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Güncellemede code yok sayılır (kod değişmez). */
public record GroupRequest(
    @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,30}$", message = "Kod büyük harf, rakam ve _ içermeli (2-30)") String code,
    @NotBlank @Size(max = 100) String name,
    @Size(max = 500) String description,
    @Min(1) @Max(3650) int validityDays,
    boolean active) {}
