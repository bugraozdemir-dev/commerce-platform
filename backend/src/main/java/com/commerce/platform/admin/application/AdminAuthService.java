package com.commerce.platform.admin.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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

@Service
public class AdminAuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final AdminUserRepository users;
    private final AdminAuditService audit;
    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    AdminAuthService(AdminUserRepository users, AdminAuditService audit, PasswordEncoder encoder) {
        this.users = users;
        this.audit = audit;
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(username -> users.findByEmail(normalize(username))
            .map(AdminPrincipal::from)
            .orElseThrow(() -> new UsernameNotFoundException("not found")));
        provider.setPasswordEncoder(encoder);
        // Bilerek bean olarak açılmaz: müşteri kimlik doğrulamasıyla karışmasın (ADR-0007).
        this.authManager = new ProviderManager(provider);
    }

    public AdminPrincipal login(String email, String rawPassword, HttpServletRequest request, HttpServletResponse response) {
        String normalized = normalize(email);
        Authentication authentication;
        try {
            authentication = authManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(normalized, rawPassword));
        } catch (AuthenticationException ex) {
            users.registerFailure(normalized, MAX_FAILURES, Instant.now().plus(LOCK_DURATION));
            UUID userId = users.findByEmail(normalized).map(AdminUser::getId).orElse(null);
            audit.record(userId, "ADMIN_LOGIN_FAILED", "ADMIN_USER", userId == null ? null : userId.toString(),
                details(normalized, "reason", ex.getClass().getSimpleName()), request.getRemoteAddr());
            throw new InvalidCredentialsException();
        }

        AdminPrincipal principal = (AdminPrincipal) authentication.getPrincipal();
        users.markLoginSuccess(principal.getId());

        // Session fixation koruması: mevcut oturum varsa ID'sini değiştir.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.getContextHolderStrategy().setContext(context);
        contextRepository.saveContext(context, request, response);

        audit.record(principal.getId(), "ADMIN_LOGIN_SUCCEEDED", "ADMIN_USER", principal.getId().toString(),
            details(normalized, null, null), request.getRemoteAddr());
        return principal;
    }

    public void logout(AdminPrincipal principal, HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        audit.record(principal.getId(), "ADMIN_LOGOUT", "ADMIN_USER", principal.getId().toString(),
            details(principal.getEmail(), null, null), request.getRemoteAddr());
    }

    private static Map<String, Object> details(String email, String key, String value) {
        Map<String, Object> d = new HashMap<>();
        d.put("email", email);
        if (key != null) {
            d.put(key, value);
        }
        return d;
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
