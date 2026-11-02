package com.commerce.platform.storage;

/** Özel nesne depolama (S3 uyumlu). Bucket herkese kapalıdır; dosyalar yalnızca uygulama üzerinden okunur. */
public interface ObjectStorage {

    record StoredObject(byte[] content, String contentType) {}

    void put(String key, byte[] content, String contentType);

    /** Nesne yoksa ObjectNotFoundException fırlatır. */
    StoredObject get(String key);

    /** Nesne zaten yoksa hata vermez (tekrar çağrılabilir/idempotent). */
    void delete(String key);
}
