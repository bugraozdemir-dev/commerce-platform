package com.commerce.platform.notifications.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Component
public class OutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(OutboxWorker.class);
    static final int BATCH_SIZE = 20;
    static final int MAX_ATTEMPTS = 8;
    static final Duration LOCK = Duration.ofMinutes(2);

    private final OutboxStore store;
    private final JavaMailSender mailSender;
    private final ObjectMapper mapper;
    private final String from;

    OutboxWorker(OutboxStore store, JavaMailSender mailSender, ObjectMapper mapper, @Value("${app.mail.from}") String from) {
        this.store = store;
        this.mailSender = mailSender;
        this.mapper = mapper;
        this.from = from;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:5000}")
    public void poll() {
        try {
            processBatch();
        } catch (RuntimeException e) {
            log.error("Outbox işleme hatası (satırlar kilit süresi dolunca yeniden denenir)", e);
        }
    }

    /** Test ve zamanlayıcı tarafından çağrılır. Kaç satır işlendiğini döner. */
    public int processBatch() {
        List<OutboxStore.Claimed> batch = store.claim(BATCH_SIZE, LOCK);
        for (OutboxStore.Claimed event : batch) {
            try {
                send(event.payload());
            } catch (Exception e) {
                // İçerik (token) loglanmaz; yalnızca kimlik, deneme sayısı ve hata türü.
                log.warn("E-posta gönderilemedi (outbox {}, deneme {}): {}", event.id(), event.attempts(), e.getClass().getSimpleName());
                store.markFailed(event.id(), event.attempts(), MAX_ATTEMPTS, e.getClass().getSimpleName() + ": " + e.getMessage());
                continue;
            }
            store.markSent(event.id());
            log.info("E-posta gönderildi (outbox {})", event.id());
        }
        return batch.size();
    }

    private void send(String payload) throws Exception {
        JsonNode p = mapper.readTree(payload);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(p.get("to").asText());
        message.setSubject(p.get("subject").asText());
        message.setText(p.get("body").asText());
        mailSender.send(message);
    }
}
