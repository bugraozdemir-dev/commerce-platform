package com.commerce.platform.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Süre dolumu temizliği (ADR-0031). Yalnızca SQL; her parti kendi işleminde (otomatik commit), böylece uzun kilit ve dev tek silme olmaz. */
@Service
public class MaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceService.class);
    private static final int BATCH = 1000;
    private static final int MAX_BATCHES = 100;

    private final JdbcTemplate jdbc;
    private final int cartGraceDays;
    private final int outboxSentDays;
    private final int outboxDeadDays;
    private final int tokenDays;
    private final int orphanCheckoutDays;
    private final int reservationDays;

    MaintenanceService(JdbcTemplate jdbc,
                       @Value("${app.cleanup.guest-cart-grace-days:1}") int cartGraceDays,
                       @Value("${app.cleanup.outbox-sent-days:30}") int outboxSentDays,
                       @Value("${app.cleanup.outbox-dead-days:90}") int outboxDeadDays,
                       @Value("${app.cleanup.token-days:7}") int tokenDays,
                       @Value("${app.cleanup.orphan-checkout-days:30}") int orphanCheckoutDays,
                       @Value("${app.cleanup.reservation-days:90}") int reservationDays) {
        this.jdbc = jdbc;
        this.cartGraceDays = cartGraceDays;
        this.outboxSentDays = outboxSentDays;
        this.outboxDeadDays = outboxDeadDays;
        this.tokenDays = tokenDays;
        this.orphanCheckoutDays = orphanCheckoutDays;
        this.reservationDays = reservationDays;
    }

    /** Silinen kayıt sayıları (tablo/kural adıyla). Bir kural hata verirse diğerleri yine çalışır. */
    public Map<String, Integer> runAll() {
        Map<String, Integer> out = new LinkedHashMap<>();
        step(out, "guest_carts", "carts",
            "customer_id is null and expires_at < now() - make_interval(days => ?)", cartGraceDays);
        step(out, "outbox_sent", "outbox_events",
            "status = 'SENT' and coalesce(processed_at, created_at) < now() - make_interval(days => ?)", outboxSentDays);
        step(out, "outbox_dead", "outbox_events",
            "status = 'DEAD' and created_at < now() - make_interval(days => ?)", outboxDeadDays);
        step(out, "customer_tokens", "customer_tokens",
            "(consumed_at is not null and consumed_at < now() - make_interval(days => ?)) or expires_at < now() - make_interval(days => ?)", tokenDays, tokenDays);
        step(out, "admin_tokens", "admin_tokens",
            "(consumed_at is not null and consumed_at < now() - make_interval(days => ?)) or expires_at < now() - make_interval(days => ?)", tokenDays, tokenDays);
        step(out, "checkout_sessions", "checkout_sessions",
            "created_at < now() - make_interval(days => ?) and not exists (select 1 from orders o where o.checkout_session_id = checkout_sessions.id)", orphanCheckoutDays);
        step(out, "stock_reservations", "stock_reservations",
            "status in ('RELEASED','EXPIRED') and closed_at < now() - make_interval(days => ?)", reservationDays);
        long total = out.values().stream().mapToLong(Integer::longValue).sum();
        if (total > 0) {
            log.info("Temizlik tamamlandı: {}", out);
        }
        return out;
    }

    private void step(Map<String, Integer> out, String name, String table, String condition, Object... args) {
        int total = 0;
        try {
            for (int i = 0; i < MAX_BATCHES; i++) {
                int deleted = jdbc.update("delete from " + table + " where id in (select id from " + table + " where " + condition + " limit " + BATCH + ")", args);
                total += deleted;
                if (deleted < BATCH) {
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.error("Temizlik adımı başarısız ({}); diğer adımlar sürüyor, sonraki turda yeniden denenir", name, e);
        }
        out.put(name, total);
    }
}
