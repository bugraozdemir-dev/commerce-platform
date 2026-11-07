package com.commerce.platform.payments.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/** refunds ve refund_items SQL erişimi. Durum geçişleri koşullu (atomik) UPDATE'tir. */
@Component
public class RefundStore {

    public record Row(UUID id, UUID paymentId, UUID orderId, String kind, long amountMinor, long shippingMinor, String currency,
                      String status, String idempotencyKey, String reason, String note, String providerReference,
                      String failureCode, UUID requestedBy, Instant createdAt) {}

    public record ItemRow(UUID orderItemId, int quantity, long amountMinor, int restockedQuantity) {}

    private static final String COLUMNS = "id, payment_id, order_id, kind, amount_minor, shipping_minor, currency, status, idempotency_key, "
        + "reason, note, provider_reference, failure_code, requested_by, created_at";

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("payment_id", UUID.class),
        rs.getObject("order_id", UUID.class), rs.getString("kind"), rs.getLong("amount_minor"), rs.getLong("shipping_minor"),
        rs.getString("currency"), rs.getString("status"), rs.getString("idempotency_key"), rs.getString("reason"), rs.getString("note"),
        rs.getString("provider_reference"), rs.getString("failure_code"), rs.getObject("requested_by", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    RefundStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(UUID paymentId, UUID orderId, String kind, long amountMinor, long shippingMinor, String currency,
                       String key, String reason, String note, UUID requestedBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into refunds (id, payment_id, order_id, kind, amount_minor, shipping_minor, currency, status, idempotency_key, "
                + "reason, note, requested_by) values (?, ?, ?, ?, ?, ?, ?, 'INITIATED', ?, ?, ?, ?)",
            id, paymentId, orderId, kind, amountMinor, shippingMinor, currency, key, reason, note, requestedBy);
        return id;
    }

    public void insertItem(UUID refundId, UUID orderItemId, int quantity, long amountMinor) {
        jdbc.update("insert into refund_items (refund_id, order_item_id, quantity, amount_minor) values (?, ?, ?, ?)",
            refundId, orderItemId, quantity, amountMinor);
    }

    public Optional<Row> find(UUID id) {
        return jdbc.query("select " + COLUMNS + " from refunds where id = ?", ROW, id).stream().findFirst();
    }

    public Optional<Row> findForUpdate(UUID id) {
        return jdbc.query("select " + COLUMNS + " from refunds where id = ? for update", ROW, id).stream().findFirst();
    }

    public Optional<Row> findByPaymentAndKey(UUID paymentId, String key) {
        return jdbc.query("select " + COLUMNS + " from refunds where payment_id = ? and idempotency_key = ?", ROW, paymentId, key)
            .stream().findFirst();
    }

    public Optional<Row> findOpen(UUID paymentId) {
        return jdbc.query("select " + COLUMNS + " from refunds where payment_id = ? and status in ('INITIATED','PENDING')", ROW, paymentId)
            .stream().findFirst();
    }

    public List<Row> listForOrder(UUID orderId) {
        return jdbc.query("select " + COLUMNS + " from refunds where order_id = ? order by created_at desc, id", ROW, orderId);
    }

    public List<ItemRow> items(UUID refundId) {
        return jdbc.query("select order_item_id, quantity, amount_minor, restocked_quantity from refund_items where refund_id = ? order by order_item_id",
            (rs, i) -> new ItemRow(rs.getObject("order_item_id", UUID.class), rs.getInt("quantity"), rs.getLong("amount_minor"),
                rs.getInt("restocked_quantity")), refundId);
    }

    /** Başarısız OLMAYAN iadelerdeki kalem başına toplam adet (açık iadeler dahil). */
    public Map<UUID, Integer> refundedQuantities(UUID orderId) {
        Map<UUID, Integer> out = new HashMap<>();
        jdbc.query("select ri.order_item_id, sum(ri.quantity) as qty from refund_items ri join refunds r on r.id = ri.refund_id "
                + "where r.order_id = ? and r.status <> 'FAILED' group by ri.order_item_id",
            rs -> {
                out.put(rs.getObject("order_item_id", UUID.class), rs.getInt("qty"));
            }, orderId);
        return out;
    }

    public boolean shippingRefunded(UUID orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from refunds where order_id = ? and status <> 'FAILED' and shipping_minor > 0)",
            Boolean.class, orderId));
    }

    // ---------- durum geçişleri (atomik)
    public int markPending(UUID id, String providerReference) {
        return jdbc.update("update refunds set status = 'PENDING', provider_reference = coalesce(?, provider_reference), updated_at = now() "
            + "where id = ? and status = 'INITIATED'", providerReference, id);
    }

    public int succeed(UUID id, String providerReference) {
        return jdbc.update("update refunds set status = 'SUCCEEDED', provider_reference = coalesce(?, provider_reference), "
            + "completed_at = now(), updated_at = now() where id = ? and status in ('INITIATED','PENDING')", providerReference, id);
    }

    public int fail(UUID id, String failureCode) {
        return jdbc.update("update refunds set status = 'FAILED', failure_code = ?, completed_at = now(), updated_at = now() "
            + "where id = ? and status in ('INITIATED','PENDING')", failureCode, id);
    }

    /** Atomik: stoğa alınan adet, iade edilen adedi aşamazsa artırılır. 0: kalem bu iadede yok ya da aşılıyor. */
    public int addRestocked(UUID refundId, UUID orderItemId, int quantity) {
        return jdbc.update("update refund_items set restocked_quantity = restocked_quantity + ? "
            + "where refund_id = ? and order_item_id = ? and restocked_quantity + ? <= quantity", quantity, refundId, orderItemId, quantity);
    }

    public List<Row> staleOpen(int minAgeMinutes, int limit) {
        return jdbc.query("select " + COLUMNS + " from refunds where status in ('INITIATED','PENDING') "
            + "and created_at <= now() - make_interval(mins => ?) order by created_at limit ?", ROW, minAgeMinutes, limit);
    }
}
