package com.commerce.platform.catalog.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.application.CatalogAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/catalog/categories")
@Tag(name = "Admin Catalog")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class CategoryAdminController {

    private final CatalogAdminService service;

    CategoryAdminController(CatalogAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Kategori oluştur. 201; slug çakışırsa 409.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CategoryResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody CategoryRequest body) {
        return service.createCategory(admin, body);
    }

    @Operation(summary = "Kategorileri listele (sıra, ad)")
    @GetMapping
    List<CategoryResponse> list() {
        return service.listCategories();
    }

    @Operation(summary = "Kategori güncelle. Döngü oluşturan üst kategori seçimi 400.")
    @PutMapping("/{id}")
    CategoryResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                            @Valid @RequestBody CategoryRequest body) {
        return service.updateCategory(admin, id, body);
    }
}
