package com.commerce.platform.storefront.api;

import com.commerce.platform.shared.ApiException;
import com.commerce.platform.storage.ObjectNotFoundException;
import com.commerce.platform.storage.ObjectStorage;
import com.commerce.platform.storefront.application.CatalogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/catalog/images")
@Tag(name = "Storefront Catalog")
class PublicImageController {

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final String CACHE = "public, max-age=31536000, immutable"; // görsel kimliği değişmez: içerik de değişmez

    private final CatalogQueryService catalog;
    private final ObjectStorage storage;

    PublicImageController(CatalogQueryService catalog, ObjectStorage storage) {
        this.catalog = catalog;
        this.storage = storage;
    }

    @Operation(summary = "Ürün görseli (yalnızca yayındaki ürünün). Uzun ömürlü önbellek, ETag, nosniff.")
    @GetMapping("/{id}")
    ResponseEntity<byte[]> image(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        String key = catalog.publicImageKey(id).orElseThrow(() -> ApiException.notFound("Görsel"));
        String etag = "\"" + id + "\"";
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).header(HttpHeaders.CACHE_CONTROL, CACHE).build();
        }
        ObjectStorage.StoredObject object;
        try {
            object = storage.get(key);
        } catch (ObjectNotFoundException e) {
            throw ApiException.notFound("Görsel");
        }
        String type = object.contentType() != null && IMAGE_TYPES.contains(object.contentType()) ? object.contentType() : "application/octet-stream";
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type)).eTag(etag)
            .header(HttpHeaders.CACHE_CONTROL, CACHE).header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'").body(object.content());
    }
}
