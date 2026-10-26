package com.commerce.platform.catalog.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Ürün DRAFT olarak oluşur; yayınlamak için güncelleme ile ACTIVE yapılır. */
public record ProductCreateRequest(
    @NotBlank @Size(max = 300) String name,
    @NotBlank @Size(max = 300) @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "slug küçük harf, rakam ve tire içermeli") String slug,
    @Size(max = 10000) String description,
    @Size(max = 200) String brand,
    @Size(max = 50) Set<UUID> categoryIds,
    @NotEmpty @Size(max = 100) List<@Valid VariantRequest> variants) {}
