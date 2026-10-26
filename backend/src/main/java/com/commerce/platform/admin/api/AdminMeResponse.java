package com.commerce.platform.admin.api;

import java.util.UUID;

public record AdminMeResponse(UUID id, String email, String role) {}
