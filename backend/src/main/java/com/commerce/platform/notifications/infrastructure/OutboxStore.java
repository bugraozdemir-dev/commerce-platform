package com.commerce.platform.notifications.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** outbox_events erişimi. Her metot kısa bir işlemdir; SMTP çağrısı bunların DIŞINDA yapılır. */
@Component
public class OutboxStore {

    public record Claimed(UUID id, String eventType, String payload, int attempts) {}

    private static final String SCRUBBED = "{\"scrubbed\":true}";

    private final JdbcTemplate jdbc;

    OutboxStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Yalnızca çağıranın işleminin içinde çalışır (MANDATORY): işlem yoksa hata verir. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String eventType, String payloadJson) {
        jdbc.update("insert into outbox_events (id, event_type, payload) values (?, ?, ?::jsonb)",
            UUID.randomUUID(), eventType, payloadJson);
    }

    /** Bekleyenleri kilitleyip döndürür. SKIP LOCKED: birden çok işçi çalışsa da aynı satırı almaz. */
    @Transactional
    public List<Claimed> claim(int limit, Duration lock) {
        return jdbc.query("""
            update outbox_events
               set locked_until = now() + make_interval(secs => ?), attempts = attempts + 1
             where id in (select id from outbox_events
                           where status = 'PENDING' and next_attempt_at <= now()
                             and (locked_until is null or locked_until < now())
                           order by created_at
                           limit ?
                           for update skip locked)
                       returning id, event_type, payload::text as payload, attempts
            """,
            (rs, i) -> new Claimed(rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("payload"), rs.getInt("attempts")),
            (double) lock.toSeconds(), limit);
    }

    /** Gönderildi: kayıt içeriği (token içerir) silinir. */
    @Transactional
    public void markSent(UUID id) {
        jdbc.update("update outbox_events set status = 'SENT', processed_at = now(), locked_until = null, "
            + "payload = ?::jsonb where id = ?", SCRUBBED, id);
    }

    @Transactional
    public void markFailed(UUID id, int attempts, int maxAttempts, String error) {
        String shortError = error.length() > 500 ? error.substring(0, 500) : error;
        if (attempts >= maxAttempts) {
            jdbc.update("update outbox_events set status = 'DEAD', processed_at = now(), locked_until = null, "
                + "last_error = ?, payload = ?::jsonb where id = ?", shortError, SCRUBBED, id);
        } else {
            double delaySeconds = 30.0 * attempts * attempts; // 30 sn, 2 dk, 4.5 dk, 8 dk ...
            jdbc.update("update outbox_events set locked_until = null, last_error = ?, "
                + "next_attempt_at = now() + make_interval(secs => ?) where id = ?", shortError, delaySeconds, id);
        }
    }
}
