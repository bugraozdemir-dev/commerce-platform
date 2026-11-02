package com.commerce.platform.cart.api;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/** Misafir sepeti çerezi. Değer biçimi doğrulanır; bozuk/yabancı değerler yok sayılır (veritabanına gitmez). */
@Component
class GuestCartCookie {

    static final String NAME = "CART_KEY";

    private final boolean secure;

    GuestCartCookie(@Value("${app.security.secure-cookies:false}") boolean secure) {
        this.secure = secure;
    }

    Optional<String> read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie c : cookies) {
            if (NAME.equals(c.getName()) && c.getValue() != null && c.getValue().matches("^[A-Za-z0-9_-]{43}$")) {
                return Optional.of(c.getValue());
            }
        }
        return Optional.empty();
    }

    void write(HttpServletResponse response, String key) {
        response.addHeader(HttpHeaders.SET_COOKIE, base(key).maxAge(Duration.ofDays(30)).build().toString());
    }

    void clear(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, base("").maxAge(Duration.ZERO).build().toString());
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure).sameSite("Lax").path("/");
    }
}
