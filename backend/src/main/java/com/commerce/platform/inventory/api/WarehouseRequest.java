package com.commerce.platform.inventory.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Oluştururken code zorunlu ve sonradan değişmez; güncellemede code yok sayılır. */
public record WarehouseRequest(
    @NotBlank @Pattern(regexp = "^[A-Z0-9_-]{2,20}$", message = "Kod büyük harf, rakam, _ ve - içermeli (2-20)") String code,
    @NotBlank @Size(max = 200) String name,
    @Size(max = 100) String city,
    @Size(max = 500) String addressLine,
    boolean active) {}
