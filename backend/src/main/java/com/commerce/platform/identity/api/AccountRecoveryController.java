package com.commerce.platform.identity.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.application.AccountRecoveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Customer Auth")
class AccountRecoveryController {

    private final AccountRecoveryService recovery;

    AccountRecoveryController(AccountRecoveryService recovery) {
        this.recovery = recovery;
    }

    @Operation(summary = "E-postadaki bağlantıdan gelen token ile adresi doğrula. Geçersiz/süresi dolmuş/kullanılmış: 400 INVALID_TOKEN.")
    @PostMapping("/verify-email")
    ResponseEntity<Void> verifyEmail(@Valid @RequestBody TokenRequest body) {
        recovery.verifyEmail(body.token());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Doğrulama e-postasını yeniden gönder (giriş gerekir). 2 dakikada bir; erken istekte 429.")
    @PostMapping("/resend-verification")
    ResponseEntity<Void> resend(@AuthenticationPrincipal CustomerPrincipal principal) {
        recovery.resendVerification(principal.getId());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Şifre sıfırlama e-postası iste. E-posta kayıtlı olsun olmasın her zaman 202.")
    @PostMapping("/forgot-password")
    ResponseEntity<Void> forgot(@Valid @RequestBody ForgotPasswordRequest body) {
        recovery.requestPasswordReset(body.email());
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Token ile yeni şifre belirle. Başarılıysa tüm müşteri oturumları kapanır.")
    @PostMapping("/reset-password")
    ResponseEntity<Void> reset(@Valid @RequestBody ResetPasswordRequest body) {
        recovery.resetPassword(body.token(), body.password());
        return ResponseEntity.noContent().build();
    }
}
