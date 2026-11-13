package com.commerce.platform.identity.application;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.shared.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
public class CustomerAuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    static final Duration SESSION_TTL = Duration.ofDays(7); // boşta kalma süresi (admin: 30 dk)

    private final CustomerRepository customers;
    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    CustomerAuthService(CustomerRepository customers, PasswordEncoder encoder) {
        this.customers = customers;
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(username -> customers.findByEmail(normalize(username))
            .map(CustomerPrincipal::from)
            .orElseThrow(() -> new UsernameNotFoundException("not found")));
        provider.setPasswordEncoder(encoder);
        // Bilerek bean olarak açılmaz: admin kimlik doğrulamasıyla karışmasın (ADR-0007).
        this.authManager = new ProviderManager(provider);
    }

    public CustomerPrincipal login(String email, String rawPassword, HttpServletRequest request, HttpServletResponse response) {
        String normalized = normalize(email);
        if (PasswordRules.tooLong(rawPassword)) {
            throw invalidCredentials(); // böyle bir şifre hiçbir hesapta olamaz
        }
        Authentication authentication;
        try {
            authentication = authManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(normalized, rawPassword));
        } catch (AuthenticationException ex) {
            customers.registerFailure(normalized, MAX_FAILURES, Instant.now().plus(LOCK_DURATION));
            throw invalidCredentials();
        }
        CustomerPrincipal principal = (CustomerPrincipal) authentication.getPrincipal();
        customers.markLoginSuccess(principal.getId());

        startSession(authentication, request, response);
        return principal;
    }

    /** Kayıt sonrası otomatik giriş için de kullanılır. */
    public void startSession(CustomerPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        startSession(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()),
            request, response);
    }

    private void startSession(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        // Session fixation koruması: mevcut oturum varsa ID'sini değiştir.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.getContextHolderStrategy().setContext(context);
        contextRepository.saveContext(context, request, response);
        var session = request.getSession(false);
        if (session != null) {
            session.setMaxInactiveInterval((int) SESSION_TTL.toSeconds());
        }
    }

    public void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    private static ApiException invalidCredentials() {
        // Olmayan kullanıcı / yanlış şifre / kilitli / pasif hesap: hepsi aynı yanıt (kullanıcı keşfini önler).
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "E-posta veya şifre hatalı.");
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
