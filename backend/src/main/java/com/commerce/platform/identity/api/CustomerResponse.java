package com.commerce.platform.identity.api;

import java.util.UUID;

public record CustomerResponse(UUID id, String email, String firstName, String lastName, boolean emailVerified) {}
