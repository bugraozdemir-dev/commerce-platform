package com.commerce.platform.identity.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.application.CustomerAuthService;
import com.commerce.platform.identity.application.CustomerRegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Customer Auth")
class CustomerAuthController {

    private final CustomerRegistrationService registration;
    private final CustomerAuthService auth;

    CustomerAuthController(CustomerRegistrationService registration, CustomerAuthService auth) {
        this.registration = registration;
        this.auth = auth;
    }

    @Operation(summary = "CSRF token al (CUSTOMER-XSRF-TOKEN çerezini de set eder)")
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @Operation(summary = "Kayıt ol ve otomatik giriş yap. E-posta kayıtlıysa 409 EMAIL_TAKEN; sözleşme sürümü eskiyse 409 TERMS_VERSION_MISMATCH.")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    CustomerResponse register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        CustomerPrincipal p = registration.register(body.email(), body.password(), body.firstName(), body.lastName(),
            body.termsVersion(), body.marketingConsent(), request.getRemoteAddr());
        auth.startSession(p, request, response);
        return new CustomerResponse(p.getId(), p.getEmail(), p.getFirstName(), p.getLastName(), false);
    }

    @Operation(summary = "Giriş. Hatada (yanlış şifre, kilitli hesap dahil) aynı 401 döner.")
    @PostMapping("/login")
    CustomerResponse login(@Valid @RequestBody CustomerLoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        CustomerPrincipal p = auth.login(body.email(), body.password(), request, response);
        return new CustomerResponse(p.getId(), p.getEmail(), p.getFirstName(), p.getLastName(), false);
    }

    @Operation(summary = "Çıkış")
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest request) {
        auth.logout(request);
        return ResponseEntity.noContent().build();
    }
}
