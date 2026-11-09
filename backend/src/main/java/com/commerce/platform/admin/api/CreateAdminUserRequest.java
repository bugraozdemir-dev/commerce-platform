package com.commerce.platform.admin.api;

import com.commerce.platform.admin.domain.AdminRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAdminUserRequest(
    @NotBlank @Email @Size(max = 254) @Pattern(regexp = "^[!-~]+$", message = "E-posta adresi yalnızca ASCII karakter içermeli") String email,
    @NotNull AdminRole role) {}
