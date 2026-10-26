package com.commerce.platform.catalog.api;

import com.commerce.platform.catalog.domain.ProductStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

public record ProductUpdateRequest(
    @NotBlank @Size(max = 300) String name,
    @NotBlank @Size(max = 300) @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "slug küçük harf, rakam ve tire içermeli") String slug,
    @Size(max = 10000) String description,
    @Size(max = 200) String brand,
    @NotNull ProductStatus status,
    @Size(max = 50) Set<UUID> categoryIds) {}
