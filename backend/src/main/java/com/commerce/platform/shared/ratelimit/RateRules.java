package com.commerce.platform.shared.ratelimit;

import org.springframework.util.AntPathMatcher;

import java.util.List;
import java.util.Set;

/** Hangi istek hangi sınıra girer (ilk eşleşen kazanır). */
final class RateRules {

    record Rule(String name, Set<String> methods, List<String> patterns, int limit, long windowSeconds, boolean needsCouponParam) {
        boolean matches(String method, String path, boolean hasCouponParam) {
            if (!methods.isEmpty() && !methods.contains(method)) {
                return false;
            }
            if (needsCouponParam && !hasCouponParam) {
                return false;
            }
            return patterns.stream().anyMatch(p -> MATCHER.match(p, path));
        }
    }

    private static final AntPathMatcher MATCHER = new AntPathMatcher();
    private static final Set<String> ANY = Set.of();
    private static final Set<String> POST = Set.of("POST");

    static final Rule EXEMPT = new Rule("exempt", ANY, List.of(), Integer.MAX_VALUE, 1, false);
    static final Rule DEFAULT = new Rule("default", ANY, List.of("/api/**"), 600, 60, false);

    private static final List<Rule> RULES = List.of(
        new Rule("exempt", ANY, List.of("/api/v1/payments/webhooks/**", "/api/v1/shipping/webhooks/**"), Integer.MAX_VALUE, 1, false),
        new Rule("login", POST, List.of("/api/v1/auth/login", "/api/v1/admin/auth/login"), 20, 300, false),
        new Rule("recovery", POST, List.of("/api/v1/auth/forgot-password", "/api/v1/auth/reset-password", "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification", "/api/v1/admin/auth/set-password"), 10, 900, false),
        new Rule("register", POST, List.of("/api/v1/auth/register"), 10, 3600, false),
        new Rule("coupon", Set.of("GET"), List.of("/api/v1/checkout/quote"), 15, 600, true),
        new Rule("checkout-write", POST, List.of("/api/v1/checkout/**"), 40, 600, false),
        new Rule("guest-order", POST, List.of("/api/v1/orders/**"), 30, 60, false),
        new Rule("cart-write", Set.of("POST", "PUT", "DELETE"), List.of("/api/v1/cart/**"), 120, 60, false),
        new Rule("images", Set.of("GET"), List.of("/api/v1/catalog/images/**"), 900, 300, false),
        new Rule("catalog", Set.of("GET"), List.of("/api/v1/catalog/**"), 300, 60, false),
        new Rule("admin", ANY, List.of("/api/v1/admin/**"), 600, 60, false));

    static Rule match(String method, String path, boolean hasCouponParam) {
        for (Rule r : RULES) {
            if (r.matches(method, path, hasCouponParam)) {
                return r.name().equals("exempt") ? EXEMPT : r;
            }
        }
        return DEFAULT;
    }

    private RateRules() {}
}
