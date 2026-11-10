package com.commerce.platform.catalog.application;

import com.commerce.platform.shared.ApiException;
import org.springframework.http.HttpStatus;

/** Görsel türü, istemcinin beyanına değil dosyanın ilk baytlarına bakılarak belirlenir. */
enum ImageType {
    JPEG("image/jpeg"), PNG("image/png"), WEBP("image/webp");

    static final int MAX_BYTES = 5 * 1024 * 1024;

    private final String contentType;

    ImageType(String contentType) {
        this.contentType = contentType;
    }

    String contentType() {
        return contentType;
    }

    static ImageType detect(byte[] b) {
        if (b == null || b.length == 0) {
            throw ApiException.badRequest("EMPTY_IMAGE", "Görsel boş.");
        }
        if (b.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "IMAGE_TOO_LARGE", "Görsel en fazla 5 MB olabilir.");
        }
        if (has(b, 0, 0xFF, 0xD8, 0xFF)) {
            return JPEG;
        }
        if (has(b, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return PNG;
        }
        if (b.length >= 12 && has(b, 0, 0x52, 0x49, 0x46, 0x46) && has(b, 8, 0x57, 0x45, 0x42, 0x50)) { // "RIFF"...."WEBP"
            return WEBP;
        }
        throw ApiException.badRequest("INVALID_IMAGE_TYPE", "Yalnızca JPG, PNG veya WebP yükleyebilirsiniz.");
    }

    private static boolean has(byte[] b, int offset, int... expected) {
        if (b.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((b[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
