package com.commerce.platform.identity.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * /api/v1/** (admin hariç; o Order(1) zincirde) için müşteri zinciri: oturum + CSRF.
 * Şimdilik yalnızca kimlik uçları açık; herkese açık katalog/sepet uçları geldikçe buraya eklenecek.
 */
@Configuration
class CustomerSecurityConfig {

    @Bean
    @Order(2)
    SecurityFilterChain customerFilterChain(HttpSecurity http,
                                            @Value("${app.security.secure-cookies:false}") boolean secureCookies) throws Exception {
        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        // Admin'den farklı ad: yerelde farklı portlar aynı çerez kutusunu paylaşır, çakışmasınlar.
        csrfRepository.setCookieName("CUSTOMER-XSRF-TOKEN");
        csrfRepository.setCookieCustomizer(c -> c.secure(secureCookies).sameSite("Lax"));

        http
            .securityMatcher("/api/v1/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                    "/api/v1/auth/verify-email", "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password").permitAll()
                .requestMatchers("/api/v1/auth/logout", "/api/v1/auth/resend-verification", "/api/v1/me", "/api/v1/me/**")
                .hasRole("CUSTOMER")
                .requestMatchers("/api/v1/groups").hasRole("CUSTOMER")
                .requestMatchers("/api/v1/cart", "/api/v1/cart/**").permitAll()
                .requestMatchers("/api/v1/checkout", "/api/v1/checkout/**").permitAll()
                .requestMatchers("/api/v1/orders/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/payments/webhooks/**").permitAll() // kimlik doğrulama imza iledir
                .requestMatchers(HttpMethod.POST, "/api/v1/shipping/webhooks/**").permitAll() // kimlik doğrulama imza iledir
                .requestMatchers(HttpMethod.GET, "/api/v1/catalog/**").permitAll()
                .anyRequest().denyAll())
            .csrf(c -> c.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                .ignoringRequestMatchers("/api/v1/payments/webhooks/**", "/api/v1/shipping/webhooks/**")) // sağlayıcının sunucusu çerez/CSRF taşımaz
            .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable())
            .logout(l -> l.disable())
            .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        return http.build();
    }
}
