package com.commerce.platform.admin.api;

import java.time.Instant;
import java.util.UUID;

/** invited: davet edilmiş ama şifresini henüz belirlememiş. locked: hatalı girişlerle geçici kilitli. */
public record AdminUserView(UUID id, String email, String role, boolean active, boolean invited, boolean locked,
                            Instant lastLoginAt, Instant createdAt) {}
