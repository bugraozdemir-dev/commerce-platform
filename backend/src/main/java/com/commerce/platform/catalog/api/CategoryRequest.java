package com.commerce.platform.catalog.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CategoryRequest(
    @NotBlank @Size(max = 200) String name,
    @NotBlank @Size(max = 200) @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "slug küçük harf, rakam ve tire içermeli") String slug,
    UUID parentId,
    @Min(0) @Max(100000) int sortOrder,
    boolean active) {}
