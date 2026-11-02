package com.commerce.platform.notifications;

import com.commerce.platform.notifications.infrastructure.OutboxStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * E-postayı outbox'a yazar; gönderimi arka plan işçisi yapar. Çağıranın açık bir veritabanı işlemi OLMALI:
 * e-posta, iş verisiyle aynı işlemde kaydedilir (biri geri alınırsa diğeri de geri alınır).
 */
@Service
public class EmailOutbox {

    private final OutboxStore store;
    private final ObjectMapper mapper;

    EmailOutbox(OutboxStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    public void enqueue(String to, String subject, String body) {
        try {
            store.enqueue("EMAIL", mapper.writeValueAsString(Map.of("to", to, "subject", subject, "body", body)));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("E-posta serileştirilemedi", e);
        }
    }
}
