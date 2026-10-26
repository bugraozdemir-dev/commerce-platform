package com.commerce.platform.shared;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * FAZ 0 PLACEHOLDER: yalnızca health uçlarını açar, geri kalan her şeyi kapatır.
 * Gerçek oturum/CSRF/rol politikası Faz 2'de (ADR-0005).
 */
@Configuration
class SecurityConfig {

    /** Admin uçları için ayrı zincir (ADR-0007). Faz 1'de gerçek admin kimlik doğrulaması bağlanacak. */
    @Bean
    @org.springframework.core.annotation.Order(1)
    SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/api/v1/admin/**")
            .authorizeHttpRequests(a -> a.anyRequest().denyAll());
        return http.build();
    }

    @Bean
    @org.springframework.core.annotation.Order(2)
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                .anyRequest().denyAll())
            .httpBasic(Customizer.withDefaults());
        return http.build();
    }
}
