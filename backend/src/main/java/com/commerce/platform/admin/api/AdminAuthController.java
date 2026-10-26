package com.commerce.platform.admin.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.application.AdminAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/auth")
@Tag(name = "Admin Auth")
class AdminAuthController {

    private final AdminAuthService auth;

    AdminAuthController(AdminAuthService auth) {
        this.auth = auth;
    }

    @Operation(summary = "CSRF token al (XSRF-TOKEN cookie'sini de set eder)")
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @Operation(summary = "Admin girişi (oturum cookie'si açar). Hatada 401; hesap kilitliyse de aynı 401.")
    @PostMapping("/login")
    AdminMeResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        AdminPrincipal p = auth.login(body.email(), body.password(), request, response);
        return new AdminMeResponse(p.getId(), p.getEmail(), p.getRole().name());
    }

    @Operation(summary = "Admin çıkışı")
    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal AdminPrincipal principal, HttpServletRequest request) {
        auth.logout(principal, request);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Oturumdaki admin")
    @GetMapping("/me")
    AdminMeResponse me(@AuthenticationPrincipal AdminPrincipal p) {
        return new AdminMeResponse(p.getId(), p.getEmail(), p.getRole().name());
    }
}
