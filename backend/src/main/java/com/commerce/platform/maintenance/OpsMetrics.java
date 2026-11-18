package com.commerce.platform.maintenance;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Operasyon ölçüleri (ADR-0031): dakikada bir veritabanından okunur ve bellekte tutulur, her Prometheus çekişinde sorgu çalışmaz.
 * Alarm kuralları izleme adımında tanımlanır.
 */
@Component
public class OpsMetrics {

    private static final Logger log = LoggerFactory.getLogger(OpsMetrics.class);

    private final JdbcTemplate jdbc;
    private final AtomicLong dead = new AtomicLong();
    private final AtomicLong overdueSeconds = new AtomicLong();
    private final AtomicLong needsReview = new AtomicLong();
    private final AtomicLong staleOpenPayments = new AtomicLong();
    private final AtomicLong staleOpenRefunds = new AtomicLong();

    OpsMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        Gauge.builder("commerce.outbox.dead", dead, AtomicLong::get).description("Gönderilemeyen (pes edilmiş) e-posta sayısı").register(registry);
        Gauge.builder("commerce.outbox.overdue.seconds", overdueSeconds, AtomicLong::get).description("Zamanı geçmiş bekleyen e-postanın yaşı (sn)").register(registry);
        Gauge.builder("commerce.payments.needs.review", needsReview, AtomicLong::get).description("İncelemede bekleyen ödeme sayısı").register(registry);
        Gauge.builder("commerce.payments.stale.open", staleOpenPayments, AtomicLong::get).description("1 saatten uzun süredir sonuçlanmamış ödeme").register(registry);
        Gauge.builder("commerce.refunds.stale.open", staleOpenRefunds, AtomicLong::get).description("1 saatten uzun süredir sonuçlanmamış iade").register(registry);
    }

    @Scheduled(initialDelay = 15_000, fixedDelay = 60_000)
    void scheduledRefresh() {
        refreshNow();
    }

    /** Ölçüleri hemen tazeler (test ve zamanlayıcı için). Hata olursa eski değerler kalır. */
    public void refreshNow() {
        try {
            long previousDead = dead.get();
            long nowDead = count("select count(*) from outbox_events where status = 'DEAD'");
            dead.set(nowDead);
            if (nowDead > previousDead) {
                log.error("ALARM: {} e-posta gönderilemedi ve pes edildi (DEAD; önceki {}). outbox_events tablosunda last_error alanına bakın.", nowDead, previousDead);
            }
            overdueSeconds.set(count("select coalesce(floor(extract(epoch from now() - min(next_attempt_at))), 0)::bigint from outbox_events "
                + "where status = 'PENDING' and next_attempt_at < now()"));
            needsReview.set(count("select count(*) from payments where needs_review"));
            staleOpenPayments.set(count("select count(*) from payments where status in ('INITIATED','PENDING') and created_at < now() - interval '1 hour'"));
            staleOpenRefunds.set(count("select count(*) from refunds where status in ('INITIATED','PENDING') and created_at < now() - interval '1 hour'"));
        } catch (RuntimeException e) {
            log.warn("Operasyon ölçüleri tazelenemedi; eski değerler korunuyor", e);
        }
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
