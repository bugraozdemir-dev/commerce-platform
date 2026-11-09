package com.commerce.platform.admin.application;

import com.commerce.platform.shared.ApiException;
import java.nio.charset.StandardCharsets;

/** Admin şifre kuralı: en az 12 karakter, en çok 72 bayt (bcrypt sınırı), e-postayla aynı olamaz. */
final class AdminPasswordRules {

    private AdminPasswordRules() {}

    static void validate(String email, String password) {
        if (password == null || password.length() < 12) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Şifre en az 12 karakter olmalı.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("PASSWORD_TOO_LONG", "Şifre en fazla 72 bayt olabilir (Türkçe karakterler 2 bayt sayılır).");
        }
        if (password.isBlank() || password.equalsIgnoreCase(email)) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Şifre e-posta adresiyle aynı olamaz.");
        }
    }
}
