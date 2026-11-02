package com.commerce.platform.identity.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
    @NotBlank @Size(max = 200) String token,
    @NotBlank @Size(min = 10, max = 200, message = "Şifre en az 10 karakter olmalı") String password) {}
