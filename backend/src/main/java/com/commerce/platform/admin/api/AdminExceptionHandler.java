package com.commerce.platform.admin.api;

import com.commerce.platform.admin.application.InvalidCredentialsException;
import com.commerce.platform.shared.ApiError;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = AdminAuthController.class)
class AdminExceptionHandler {

    /** Kullanıcı yok / yanlış parola / kilitli / pasif: hepsi aynı yanıt (kullanıcı keşfini önler). */
    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ApiError> invalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(ApiError.of("INVALID_CREDENTIALS", "E-posta veya şifre hatalı."));
    }
}
