package com.commerce.platform.identity.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** postalCode yoksa null gönderin (boş metin geçersizdir). */
public record AddressRequest(
    @NotBlank @Size(max = 50) String label,
    @NotBlank @Size(max = 200) String recipientName,
    @NotBlank @Size(max = 30) String phone,
    @NotBlank @Size(max = 100) String province,
    @NotBlank @Size(max = 100) String district,
    @Size(max = 150) String neighborhood,
    @NotBlank @Size(max = 500) String addressLine,
    @Pattern(regexp = "^[0-9]{5}$", message = "Posta kodu 5 haneli olmalı") String postalCode,
    boolean makeDefault) {}
