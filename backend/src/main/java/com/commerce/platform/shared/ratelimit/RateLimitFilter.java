package com.commerce.platform.shared.ratelimit;

import com.commerce.platform.shared.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** İstemci adresi başına hız sınırı (ADR-0029). Spring Security'den önce çalışır. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@ConditionalOnProperty(name = "app.ratelimit.enabled", havingValue = "true")
class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final Pattern IP = Pattern.compile("^[0-9a-fA-F:.]{3,45}$");

    private final RateLimiter limiter = new RateLimiter(System::currentTimeMillis, 200_000);
    private final ObjectMapper mapper;
    private final boolean trustForwardedFor;

    RateLimitFilter(ObjectMapper mapper, @Value("${app.ratelimit.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.mapper = mapper;
        this.trustForwardedFor = trustForwardedFor;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String ip = clientIp(request);
        if (ip == null) { // sunucudan sunucuya çağrı: sınırlanmaz (backend portu internete açık olmamalı)
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI().replaceAll(";[^/]*", "");
        String query = request.getQueryString();
        boolean hasCoupon = query != null && ("&" + query).contains("&coupon=");
        RateRules.Rule rule = RateRules.match(request.getMethod(), path, hasCoupon);
        if (rule == RateRules.EXEMPT) {
            chain.doFilter(request, response);
            return;
        }
        RateLimiter.Decision decision = limiter.tryAcquire(rule.name() + "|" + ip, rule.limit(), rule.windowSeconds());
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        log.warn("Hız sınırı aşıldı (kural {}, adres {})", rule.name(), ip);
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
        response.setContentType("application/json;charset=" + StandardCharsets.UTF_8.name());
        response.getWriter().write(mapper.writeValueAsString(ApiError.of("RATE_LIMITED", "Çok fazla istek gönderdiniz. Lütfen biraz bekleyip tekrar deneyin.")));
    }

    /** null: sunucudan sunucuya çağrı (sınırlanmaz). */
    private String clientIp(HttpServletRequest request) {
        if (!trustForwardedFor) {
            return request.getRemoteAddr();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return null;
        }
        String first = forwarded.split(",")[0].trim();
        return IP.matcher(first).matches() ? first : request.getRemoteAddr();
    }

    @Scheduled(fixedDelay = 60_000)
    void sweep() {
        limiter.sweep();
    }
}
