package com.commerce.platform.storage;

public class ObjectNotFoundException extends RuntimeException {
    public ObjectNotFoundException(String key) {
        super("Nesne bulunamadı: " + key);
    }
}
