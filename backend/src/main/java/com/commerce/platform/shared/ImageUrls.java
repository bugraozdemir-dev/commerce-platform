package com.commerce.platform.shared;

import java.util.UUID;

/** Ürün görseli adresinin TEK üreticisi. Görseller CDN'e/herkese açık bucket'a taşınınca (ADR-0028 b) yalnızca bu sınıf değişir. */
public final class ImageUrls {

    private ImageUrls() {}

    public static String of(UUID imageId) {
        return "/api/v1/catalog/images/" + imageId;
    }
}
