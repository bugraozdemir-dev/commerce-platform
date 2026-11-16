package com.commerce.platform.shared.ratelimit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateRulesTest {

    private static String rule(String method, String path, boolean coupon) {
        return RateRules.match(method, path, coupon).name();
    }

    @Test
    void sensitiveEndpointsGetTheirOwnTightRules() {
        assertThat(rule("POST", "/api/v1/auth/login", false)).isEqualTo("login");
        assertThat(rule("POST", "/api/v1/admin/auth/login", false)).isEqualTo("login");
        assertThat(rule("POST", "/api/v1/auth/forgot-password", false)).isEqualTo("recovery");
        assertThat(rule("POST", "/api/v1/admin/auth/set-password", false)).isEqualTo("recovery");
        assertThat(rule("POST", "/api/v1/auth/register", false)).isEqualTo("register");
        assertThat(rule("GET", "/api/v1/checkout/quote", true)).isEqualTo("coupon");
        assertThat(rule("GET", "/api/v1/checkout/quote", false)).isEqualTo("default");
        assertThat(rule("POST", "/api/v1/checkout/sessions/abc/confirm", false)).isEqualTo("checkout-write");
        assertThat(rule("POST", "/api/v1/orders/lookup", false)).isEqualTo("guest-order");
        assertThat(rule("DELETE", "/api/v1/cart/items/x", false)).isEqualTo("cart-write");
    }

    @Test
    void readsWebhooksAndAdminAreClassifiedSeparately() {
        assertThat(rule("GET", "/api/v1/catalog/products", false)).isEqualTo("catalog");
        assertThat(rule("GET", "/api/v1/catalog/images/abc", false)).isEqualTo("images");
        assertThat(rule("POST", "/api/v1/payments/webhooks/sandbox", false)).isEqualTo("exempt");
        assertThat(rule("POST", "/api/v1/shipping/webhooks/sandbox", false)).isEqualTo("exempt");
        assertThat(rule("GET", "/api/v1/admin/orders", false)).isEqualTo("admin");
        assertThat(rule("GET", "/api/v1/me", false)).isEqualTo("default");
    }
}
