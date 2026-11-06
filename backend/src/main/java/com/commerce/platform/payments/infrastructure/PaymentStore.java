package com.commerce.platform.payments.infrastructure;

import com.commerce.platform.payments.domain.PaymentStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** payments ve payment_events SQL erişimi. Durum geçişleri koşullu (atomik) UPDATE'tir. */
@Component
public class PaymentStore {

    public record Row(UUID id, UUID orderId, String provider, String idempotencyKey, String status, long amountMinor,
                      String currency, String providerReference, String redirectUrl, String failureCode,
                      boolean needsReview, String reviewReason, Instant createdAt) {}

    private static final String COLUMNS = "id, order_id, provider, idempotency_key, status, amount_minor, currency, "
        + "provider_reference, redirect_url, failure_code, needs_review, review_reason, created_at";

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
        rs.getString("provider"), rs.getString("idempotency_key"), rs.getString("status"), rs.getLong("amount_minor"),
        rs.getString("currency"), rs.getString("provider_reference"), rs.getString("redirect_url"), rs.getString("failure_code"),
        rs.getBoolean("needs_review"), rs.getString("review_reason"), rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    PaymentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Aynı siparişin eşzamanlı ödeme başlatmalarını sıraya sokar (işlem sonunda kilit kalkar). */
    public void lockOrder(UUID orderId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, "payment-order:" + orderId);
    }

    public Optional<Row> find(UUID id) {
        return jdbc.query("select " + COLUMNS + " from payments where id = ?", ROW, id).stream().findFirst();
    }

    public Optional<Row> findForUpdate(UUID id) {
        return jdbc.query("select " + COLUMNS + " from payments where id = ? for update", ROW, id).stream().findFirst();
    }

    public Optional<Row> findByOrderAndKey(UUID orderId, String key) {
        return jdbc.query("select " + COLUMNS + " from payments where order_id = ? and idempotency_key = ?", ROW, orderId, key)
            .stream().findFirst();
    }

    public Optional<Row> findActive(UUID orderId) {
        return jdbc.query("select " + COLUMNS + " from payments where order_id = ? and status in ('INITIATED','PENDING')", ROW, orderId)
            .stream().findFirst();
    }

    public boolean hasSucceeded(UUID orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from payments where order_id = ? and status = 'SUCCEEDED')",
            Boolean.class, orderId));
    }

    public int countForOrder(UUID orderId) {
        Integer n = jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, orderId);
        return n == null ? 0 : n;
    }

    public List<Row> listForOrder(UUID orderId) {
        return jdbc.query("select " + COLUMNS + " from payments where order_id = ? order by created_at desc, id", ROW, orderId);
    }

    public UUID insert(UUID orderId, String provider, String key, long amountMinor, String currency) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into payments (id, order_id, provider, idempotency_key, status, amount_minor, currency) "
            + "values (?, ?, ?, ?, 'INITIATED', ?, ?)", id, orderId, provider, key, amountMinor, currency);
        return id;
    }

    /** Sağlayıcı oluşturma yanıtı: yalnızca hâlâ INITIATED ise PENDING olur (webhook daha önce ilerlettiyse dokunulmaz). */
    public int markPending(UUID id, String providerReference, String redirectUrl) {
        return jdbc.update("update payments set status = 'PENDING', provider_reference = coalesce(provider_reference, ?), "
            + "redirect_url = ?, updated_at = now() where id = ? and status = 'INITIATED'", providerReference, redirectUrl, id);
    }

    public int setProviderReferenceIfNull(UUID id, String providerReference) {
        if (providerReference == null || providerReference.isBlank()) {
            return 0;
        }
        return jdbc.update("update payments set provider_reference = ?, updated_at = now() where id = ? and provider_reference is null",
            providerReference, id);
    }

    /** Atomik geçiş: yalnızca beklenen önceki durumdaysa uygulanır (sayı 0 ise başka bir işlem değiştirmiştir). */
    public int transition(UUID id, PaymentStatus from, PaymentStatus to, String failureCode) {
        if (!from.canTransitionTo(to)) {
            throw new IllegalStateException("Geçersiz ödeme geçişi: " + from + " -> " + to);
        }
        boolean terminal = to == PaymentStatus.SUCCEEDED || to == PaymentStatus.FAILED || to == PaymentStatus.CANCELLED;
        return jdbc.update("update payments set status = ?, failure_code = coalesce(?, failure_code), "
                + "completed_at = case when ? then now() else completed_at end, updated_at = now() where id = ? and status = ?",
            to.name(), failureCode, terminal, id, from.name());
    }

    public void setNeedsReview(UUID id, String reason) {
        jdbc.update("update payments set needs_review = true, review_reason = ?, updated_at = now() where id = ?", reason, id);
    }

    // ---------- webhook olayları
    /** Olayı kaydeder. false: bu olay daha önce işlendi (tekrar). Eşzamanlı tekrarlar benzersiz indekste sıraya girer. */
    public boolean insertEvent(String provider, String eventId, UUID paymentId, String type, String payload) {
        return jdbc.update("insert into payment_events (id, provider, provider_event_id, payment_id, event_type, payload) "
                + "values (?, ?, ?, ?, ?, ?) on conflict (provider, provider_event_id) do nothing",
            UUID.randomUUID(), provider, eventId, paymentId, type, payload) == 1;
    }

    public void setEventOutcome(String provider, String eventId, String outcome) {
        jdbc.update("update payment_events set outcome = ? where provider = ? and provider_event_id = ?", outcome, provider, eventId);
    }
}
