package com.commerce.platform.notifications.infrastructure;

import com.commerce.platform.notifications.OutboxHandler;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(OutboxWorker.class);
    static final int BATCH_SIZE = 20;
    static final int MAX_ATTEMPTS = 8;
    static final Duration LOCK = Duration.ofMinutes(2);

    private final OutboxStore store;
    private final Map<String, OutboxHandler> handlers;

    OutboxWorker(OutboxStore store, List<OutboxHandler> handlers) {
        this.store = store;
        this.handlers = handlers.stream().collect(Collectors.toMap(OutboxHandler::eventType, Function.identity()));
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
                OutboxHandler handler = handlers.get(event.eventType());
                if (handler == null) {
                    throw new IllegalStateException("Bilinmeyen olay türü: " + event.eventType());
                }
                handler.handle(event.payload());
            } catch (Exception e) {
                // İçerik (token, anahtar vb.) loglanmaz; yalnızca kimlik, tür, deneme sayısı ve hata türü.
                log.warn("Outbox olayı işlenemedi (id {}, tür {}, deneme {}): {}",
                    event.id(), event.eventType(), event.attempts(), e.getClass().getSimpleName());
                store.markFailed(event.id(), event.attempts(), MAX_ATTEMPTS, e.getClass().getSimpleName() + ": " + e.getMessage());
                continue;
            }
            store.markSent(event.id());
            log.info("Outbox olayı işlendi (id {}, tür {})", event.id(), event.eventType());
        }
        return batch.size();
    }
}
