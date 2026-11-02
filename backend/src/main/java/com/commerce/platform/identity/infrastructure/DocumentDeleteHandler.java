package com.commerce.platform.identity.infrastructure;

import com.commerce.platform.notifications.OutboxHandler;
import com.commerce.platform.storage.ObjectStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Karardan sonra belgeyi depolamadan siler, sonra satırdaki anahtarı temizler. Tekrar çalışması zararsızdır. */
@Component
class DocumentDeleteHandler implements OutboxHandler {

    private final ObjectStorage storage;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    DocumentDeleteHandler(ObjectStorage storage, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.storage = storage;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public String eventType() {
        return "DOCUMENT_DELETE";
    }

    @Override
    public void handle(String payloadJson) throws Exception {
        String key = mapper.readTree(payloadJson).get("key").asText();
        storage.delete(key); // başarısız olursa istisna: olay tekrar denenir, satırdaki anahtar durur
        jdbc.update("update customer_group_memberships set document_key = null, document_deleted_at = now() "
            + "where document_key = ?", key);
    }
}
