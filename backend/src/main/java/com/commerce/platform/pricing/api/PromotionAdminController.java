package com.commerce.platform.pricing.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.pricing.application.PromotionAdminService;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/promotions")
@Tag(name = "Admin Promotions")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class PromotionAdminController {

    private final PromotionAdminService service;

    PromotionAdminController(PromotionAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Kampanyaları listele (yeni önce). page 0'dan, size en çok 100.")
    @GetMapping
    PageResponse<PromotionResponse> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @Operation(summary = "Kampanya detayı (kullanım sayısı ve hedeflerle)")
    @GetMapping("/{id}")
    PromotionResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "Kampanya oluştur. 409 COUPON_CODE_TAKEN; 400: INVALID_EFFECT, INVALID_WINDOW, GROUP_NOT_FOUND, TARGET_NOT_FOUND.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PromotionResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody PromotionRequest body) {
        return service.create(admin, body);
    }

    @Operation(summary = "Kampanya güncelle (pasife alma dahil). Kupon kodu değişemez: 400 COUPON_CODE_IMMUTABLE. Mevcut siparişler etkilenmez.")
    @PutMapping("/{id}")
    PromotionResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                             @Valid @RequestBody PromotionRequest body) {
        return service.update(admin, id, body);
    }
}
