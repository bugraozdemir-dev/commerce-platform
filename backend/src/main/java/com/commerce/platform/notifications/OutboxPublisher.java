package com.commerce.platform.notifications;

import com.commerce.platform.notifications.infrastructure.OutboxStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/** Genel olay yayıncısı. EmailOutbox gibi, çağıranın açık bir veritabanı işlemi OLMALI (aynı işlemde kaydedilir). */
@Service
public class OutboxPublisher {

    private final OutboxStore store;
    private final ObjectMapper mapper;

    OutboxPublisher(OutboxStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    public void publish(String eventType, Map<String, Object> payload) {
        try {
            store.enqueue(eventType, mapper.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Olay serileştirilemedi", e);
        }
    }
}
