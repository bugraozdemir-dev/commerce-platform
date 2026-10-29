package com.commerce.platform.catalog.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.application.BrandAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/catalog/brands")
@Tag(name = "Admin Catalog")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class BrandAdminController {

    private final BrandAdminService service;

    BrandAdminController(BrandAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Marka oluştur. Aynı marka (Türkçe harf/büyük-küçük farkı yok sayılarak) varsa 409 BRAND_EXISTS.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    BrandResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody BrandRequest body) {
        return service.create(admin, body);
    }

    @Operation(summary = "Markaları ürün sayılarıyla listele")
    @GetMapping
    List<BrandResponse> list() {
        return service.list();
    }

    @Operation(summary = "Marka adını/aktifliğini güncelle. Başka bir markayla çakışırsa 409.")
    @PutMapping("/{id}")
    BrandResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                         @Valid @RequestBody BrandUpdateRequest body) {
        return service.update(admin, id, body);
    }

    @Operation(summary = "Markayı hedef markayla birleştir: ürünler taşınır, bu marka silinir.")
    @PostMapping("/{id}/merge")
    BrandResponse merge(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                        @Valid @RequestBody BrandMergeRequest body) {
        return service.merge(admin, id, body.targetId());
    }
}
