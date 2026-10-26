package com.commerce.platform.catalog.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.application.CatalogAdminService;
import com.commerce.platform.catalog.domain.ProductStatus;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/catalog")
@Tag(name = "Admin Catalog")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class ProductAdminController {

    private final CatalogAdminService service;

    ProductAdminController(CatalogAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Ürünü varyantlarıyla oluştur (DRAFT). SKU/slug çakışmasında 409.")
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    ProductResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody ProductCreateRequest body) {
        return service.createProduct(admin, body);
    }

    @Operation(summary = "Ürün listesi: q (ad), status, page (0'dan), size (en çok 100). Sıralama: en yeni önce.")
    @GetMapping("/products")
    PageResponse<ProductSummary> list(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) ProductStatus status,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return service.listProducts(q, status, page, size);
    }

    @Operation(summary = "Ürün detayı (varyantlarla)")
    @GetMapping("/products/{id}")
    ProductResponse get(@PathVariable UUID id) {
        return service.getProduct(id);
    }

    @Operation(summary = "Ürün güncelle / yayınla. ACTIVE için en az bir aktif varyant gerekir (400).")
    @PutMapping("/products/{id}")
    ProductResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                           @Valid @RequestBody ProductUpdateRequest body) {
        return service.updateProduct(admin, id, body);
    }

    @Operation(summary = "Ürüne varyant ekle. SKU çakışırsa 409.")
    @PostMapping("/products/{id}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    VariantResponse addVariant(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                               @Valid @RequestBody VariantRequest body) {
        return service.addVariant(admin, id, body);
    }

    @Operation(summary = "Varyant güncelle (SKU değişmez)")
    @PutMapping("/variants/{variantId}")
    VariantResponse updateVariant(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID variantId,
                                  @Valid @RequestBody VariantUpdateRequest body) {
        return service.updateVariant(admin, variantId, body);
    }
}
