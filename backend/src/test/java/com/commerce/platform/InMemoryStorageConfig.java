package com.commerce.platform;

import com.commerce.platform.storage.ObjectNotFoundException;
import com.commerce.platform.storage.ObjectStorage;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@TestConfiguration
public class InMemoryStorageConfig {

    @Bean
    @Primary
    InMemoryObjectStorage inMemoryObjectStorage() {
        return new InMemoryObjectStorage();
    }

    public static class InMemoryObjectStorage implements ObjectStorage {

        public final Map<String, StoredObject> objects = new ConcurrentHashMap<>();

        @Override
        public void put(String key, byte[] content, String contentType) {
            objects.put(key, new StoredObject(content, contentType));
        }

        @Override
        public StoredObject get(String key) {
            StoredObject o = objects.get(key);
            if (o == null) {
                throw new ObjectNotFoundException(key);
            }
            return o;
        }

        @Override
        public void delete(String key) {
            objects.remove(key);
        }
    }
}
