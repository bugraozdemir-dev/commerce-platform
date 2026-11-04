package com.commerce.platform.inventory.application;

import com.commerce.platform.inventory.StockReservations;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Süresi dolan rezervasyonları periyodik serbest bırakır. Zamanlayıcılar testlerde kapalıdır (app.outbox.enabled=false). */
@Component
class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final StockReservations reservations;

    ReservationExpiryJob(StockReservations reservations) {
        this.reservations = reservations;
    }

    @Scheduled(fixedDelayString = "${app.inventory.expiry-poll-ms:60000}")
    void run() {
        try {
            int expired = reservations.expireDue();
            if (expired > 0) {
                log.info("{} rezervasyon süresi dolduğu için serbest bırakıldı", expired);
            }
        } catch (RuntimeException e) {
            log.error("Rezervasyon süre dolumu işi hatası", e);
        }
    }
}
