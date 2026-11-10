package com.commerce.platform.catalog.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.application.ProductImageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/catalog/products/{productId}/images")
@Tag(name = "Admin Catalog")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class ProductImageAdminController {

    private final ProductImageService images;

    ProductImageAdminController(ProductImageService images) {
        this.images = images;
    }

    @Operation(summary = "Ürün görselleri (sıralı)")
    @GetMapping
    List<ImageView> list(@PathVariable UUID productId) {
        return images.list(productId);
    }

    @Operation(summary = "Görsel yükle (multipart: file, altText, variantId isteğe bağlı). JPG/PNG/WebP, en çok 5 MB, üründe en çok 20. "
        + "400: INVALID_IMAGE_TYPE, EMPTY_IMAGE, VARIANT_NOT_FOUND; 409 TOO_MANY_IMAGES; 413 IMAGE_TOO_LARGE.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ImageView upload(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID productId, @RequestParam("file") MultipartFile file,
                     @RequestParam(required = false) String altText, @RequestParam(required = false) UUID variantId) throws IOException {
        return images.upload(admin, productId, file.getBytes(), altText, variantId);
    }

    @Operation(summary = "Alt metni ve sırayı güncelle")
    @PutMapping("/{imageId}")
    ImageView update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID productId, @PathVariable UUID imageId,
                     @Valid @RequestBody ImageUpdateRequest body) {
        return images.update(admin, productId, imageId, body.altText(), body.sortOrder());
    }

    @Operation(summary = "Görseli sil")
    @DeleteMapping("/{imageId}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID productId, @PathVariable UUID imageId) {
        images.delete(admin, productId, imageId);
        return ResponseEntity.noContent().build();
    }
}
