package com.commerce.platform.identity.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** customer_consents'e yalnızca ekleme yapar (ispat kaydı; güncelleme/silme yok). */
@Component
class ConsentRecorder {

    private final JdbcTemplate jdbc;

    ConsentRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void record(UUID customerId, String type, boolean granted, String documentVersion, String ip) {
        jdbc.update("""
            insert into customer_consents (id, customer_id, consent_type, granted, document_version, ip_address)
            values (?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), customerId, type, granted, documentVersion, ip);
    }
}
