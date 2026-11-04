package com.commerce.platform.orders.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Ödeme süresi dolan siparişleri iptal eder. Zamanlayıcılar testlerde kapalıdır (app.outbox.enabled=false). */
@Component
class OrderAutoCancelJob {

    private static final Logger log = LoggerFactory.getLogger(OrderAutoCancelJob.class);

    private final OrderService orders;

    OrderAutoCancelJob(OrderService orders) {
        this.orders = orders;
    }

    @Scheduled(fixedDelayString = "${app.orders.auto-cancel-poll-ms:60000}")
    void run() {
        try {
            int cancelled = orders.autoCancelDue();
            if (cancelled > 0) {
                log.info("{} sipariş ödeme süresi dolduğu için iptal edildi", cancelled);
            }
        } catch (RuntimeException e) {
            log.error("Sipariş otomatik iptal işi hatası", e);
        }
    }
}
