package com.commerce.platform.identity.api;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @NotBlank @Email @Size(max = 254)
    @Pattern(regexp = "^[!-~]+$", message = "E-posta adresi yalnızca ASCII karakter içermeli") String email,
    @NotBlank @Size(min = 10, max = 200, message = "Şifre en az 10 karakter olmalı") String password,
    @NotBlank @Size(max = 100) String firstName,
    @NotBlank @Size(max = 100) String lastName,
    @AssertTrue(message = "Üyelik sözleşmesini kabul etmelisiniz") boolean termsAccepted,
    @NotBlank @Size(max = 50) String termsVersion,
    boolean marketingConsent) {}
