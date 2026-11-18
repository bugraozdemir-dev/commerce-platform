package com.commerce.platform.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Günlük temizlik. Zamanlayıcılar testlerde kapalıdır; app.cleanup.enabled=false ile ayrıca kapatılabilir. */
@Component
@ConditionalOnProperty(name = "app.cleanup.enabled", havingValue = "true", matchIfMissing = true)
class MaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceJob.class);

    private final MaintenanceService maintenance;

    MaintenanceJob(MaintenanceService maintenance) {
        this.maintenance = maintenance;
    }

    @Scheduled(cron = "${app.cleanup.cron:0 30 3 * * *}", zone = "Europe/Istanbul")
    void run() {
        try {
            maintenance.runAll();
        } catch (RuntimeException e) {
            log.error("Günlük temizlik işi hatası", e);
        }
    }
}
