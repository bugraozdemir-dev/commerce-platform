package com.commerce.platform.admin.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.application.AdminAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Admin Password")
class AdminPasswordController {

    private final AdminAccountService accounts;

    AdminPasswordController(AdminAccountService accounts) {
        this.accounts = accounts;
    }

    @Operation(summary = "Herkese açık (CSRF gerekir): davet/sıfırlama bağlantısındaki token ile şifre belirle. 400 INVALID_TOKEN, WEAK_PASSWORD, PASSWORD_TOO_LONG. Hesabın tüm oturumları kapanır.")
    @PostMapping("/api/v1/admin/auth/set-password")
    ResponseEntity<Void> setPassword(@Valid @RequestBody SetPasswordRequest body) {
        accounts.setPasswordWithToken(body.token(), body.password());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Kendi şifreni değiştir (mevcut şifre gerekir). Diğer oturumların kapanır, bu oturum açık kalır. 400 WRONG_PASSWORD, WEAK_PASSWORD.")
    @PostMapping("/api/v1/admin/auth/change-password")
    ResponseEntity<Void> changePassword(@AuthenticationPrincipal AdminPrincipal admin, HttpServletRequest request,
                                        @Valid @RequestBody ChangePasswordRequest body) {
        HttpSession session = request.getSession(false);
        accounts.changeOwnPassword(admin, session == null ? "" : session.getId(), body.currentPassword(), body.newPassword());
        return ResponseEntity.noContent().build();
    }
}
