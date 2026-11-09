package com.commerce.platform.admin.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.application.AdminAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@Tag(name = "Admin Users")
@PreAuthorize("hasRole('ADMIN_OWNER')")
class AdminUserController {

    private final AdminAccountService accounts;

    AdminUserController(AdminAccountService accounts) {
        this.accounts = accounts;
    }

    @Operation(summary = "Yönetici hesapları (en eski önce)")
    @GetMapping
    List<AdminUserView> list() {
        return accounts.list();
    }

    @Operation(summary = "Yönetici davet et: e-posta + rol; kullanıcıya şifre belirleme bağlantısı (72 sa) gider. 409 ADMIN_EMAIL_TAKEN.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AdminUserView invite(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody CreateAdminUserRequest body) {
        return accounts.invite(admin, body.email(), body.role());
    }

    @Operation(summary = "Rol/durum güncelle. Hedefin oturumları kapanır. 400 SELF_CHANGE (kendin), 409 LAST_OWNER (son aktif Sahip).")
    @PutMapping("/{id}")
    AdminUserView update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id, @Valid @RequestBody UpdateAdminUserRequest body) {
        return accounts.update(admin, id, body.role(), body.active());
    }

    @Operation(summary = "Davet bağlantısını yenile (şifresiz hesap) ya da şifre sıfırlama bağlantısı gönder (2 sa). Dakikada en çok bir: 429 LINK_TOO_SOON. 409 ADMIN_NOT_ACTIVE.")
    @PostMapping("/{id}/send-link")
    ResponseEntity<Void> sendLink(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id) {
        accounts.sendLink(admin, id);
        return ResponseEntity.noContent().build();
    }
}
