package com.commerce.platform.admin.api;

import com.commerce.platform.admin.domain.AdminRole;
import jakarta.validation.constraints.NotNull;

public record UpdateAdminUserRequest(@NotNull AdminRole role, boolean active) {}
