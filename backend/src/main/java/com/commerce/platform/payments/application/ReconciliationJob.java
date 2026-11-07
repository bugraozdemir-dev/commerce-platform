package com.commerce.platform.payments.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Uzlaştırmayı periyodik çalıştırır. Zamanlayıcılar testlerde kapalıdır (app.outbox.enabled=false). */
@Component
class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final ReconciliationService reconciliation;

    ReconciliationJob(ReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    @Scheduled(fixedDelayString = "${app.payments.reconcile-poll-ms:60000}")
    void run() {
        try {
            int payments = reconciliation.reconcilePayments();
            int refunds = reconciliation.reconcileRefunds();
            if (payments > 0 || refunds > 0) {
                log.info("Uzlaştırma: {} ödeme, {} iade sonuçlandı", payments, refunds);
            }
        } catch (RuntimeException e) {
            log.error("Uzlaştırma işi hatası", e);
        }
    }
}
