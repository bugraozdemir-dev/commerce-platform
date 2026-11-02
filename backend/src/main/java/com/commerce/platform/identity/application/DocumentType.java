package com.commerce.platform.identity.application;

import com.commerce.platform.shared.ApiException;
import org.springframework.http.HttpStatus;

/** Belge türü, istemcinin beyanına değil dosyanın ilk baytlarına bakılarak belirlenir. */
public enum DocumentType {
    PDF("application/pdf", "pdf"),
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png");

    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private final String contentType;
    private final String extension;

    DocumentType(String contentType, String extension) {
        this.contentType = contentType;
        this.extension = extension;
    }

    public String contentType() { return contentType; }
    public String extension() { return extension; }

    public static DocumentType detect(byte[] b) {
        if (b == null || b.length == 0) {
            throw ApiException.badRequest("EMPTY_DOCUMENT", "Belge boş.");
        }
        if (b.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "DOCUMENT_TOO_LARGE", "Belge en fazla 5 MB olabilir.");
        }
        if (startsWith(b, 0x25, 0x50, 0x44, 0x46, 0x2D)) {
            return PDF; // "%PDF-"
        }
        if (startsWith(b, 0xFF, 0xD8, 0xFF)) {
            return JPEG;
        }
        if (startsWith(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return PNG;
        }
        throw ApiException.badRequest("INVALID_DOCUMENT_TYPE", "Yalnızca PDF, JPG veya PNG yükleyebilirsiniz.");
    }

    public static DocumentType fromContentType(String contentType) {
        for (DocumentType t : values()) {
            if (t.contentType.equals(contentType)) {
                return t;
            }
        }
        return PDF;
    }

    private static boolean startsWith(byte[] b, int... prefix) {
        if (b.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((b[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
