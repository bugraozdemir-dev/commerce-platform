package com.commerce.platform.identity.application;

import com.commerce.platform.shared.ApiException;
import java.nio.charset.StandardCharsets;

final class PasswordRules {

    static final int MAX_BYTES = 72; // bcrypt yalnızca ilk 72 baytı kullanır

    private PasswordRules() {}

    static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }

    static void check(String password, String normalizedEmail) {
        if (tooLong(password)) {
            throw ApiException.badRequest("PASSWORD_TOO_LONG",
                "Şifre en fazla 72 bayt olabilir (Türkçe harfler 2 bayt sayılır).");
        }
        if (password.length() < 10 || password.isBlank() || password.equalsIgnoreCase(normalizedEmail)) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Şifre en az 10 karakter olmalı ve e-posta adresinden farklı olmalı.");
        }
    }
}
