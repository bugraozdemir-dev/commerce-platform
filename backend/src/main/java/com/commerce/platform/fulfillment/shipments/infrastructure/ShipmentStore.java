package com.commerce.platform.fulfillment.shipments.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/** shipments, shipment_items ve shipment_events SQL erişimi. Geçişler koşullu (atomik) UPDATE'tir. */
@Component
public class ShipmentStore {

    public record Row(UUID id, UUID orderId, String provider, String carrierCode, String idempotencyKey, String status, String providerReference,
                      String trackingNumber, String labelUrl, String failureCode, Instant createdAt, Instant shippedAt, Instant deliveredAt) {}

    public record ItemRow(UUID orderItemId, int quantity) {}
    public record RecentRow(UUID id, String orderNumber, String status, String trackingNumber, Instant createdAt) {}

    private static final String COLUMNS = "id, order_id, provider, carrier_code, idempotency_key, status, provider_reference, tracking_number, "
        + "label_url, failure_code, created_at, shipped_at, delivered_at";

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
        rs.getString("provider"), rs.getString("carrier_code"), rs.getString("idempotency_key"), rs.getString("status"),
        rs.getString("provider_reference"), rs.getString("tracking_number"), rs.getString("label_url"), rs.getString("failure_code"),
        instant(rs.getObject("created_at", OffsetDateTime.class)), instant(rs.getObject("shipped_at", OffsetDateTime.class)),
        instant(rs.getObject("delivered_at", OffsetDateTime.class)));

    private final JdbcTemplate jdbc;

    ShipmentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(OffsetDateTime t) {
        return t == null ? null : t.toInstant();
    }

    /** Aynı siparişin gönderi işlemlerini sıraya sokar (işlem sonunda kilit kalkar). Kilit sırası: önce bu, sonra gönderi satırı. */
    public void lockOrder(UUID orderId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, "shipment-order:" + orderId);
    }

    public UUID insert(UUID orderId, String provider, String carrierCode, String key, UUID requestedBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into shipments (id, order_id, provider, carrier_code, idempotency_key, status, requested_by) values (?, ?, ?, ?, ?, 'REQUESTED', ?)",
            id, orderId, provider, carrierCode, key, requestedBy);
        return id;
    }

    public void insertItem(UUID shipmentId, UUID orderItemId, int quantity) {
        jdbc.update("insert into shipment_items (shipment_id, order_item_id, quantity) values (?, ?, ?)", shipmentId, orderItemId, quantity);
    }

    public Optional<Row> find(UUID id) {
        return jdbc.query("select " + COLUMNS + " from shipments where id = ?", ROW, id).stream().findFirst();
    }

    public Optional<Row> findForUpdate(UUID id) {
        return jdbc.query("select " + COLUMNS + " from shipments where id = ? for update", ROW, id).stream().findFirst();
    }

    public Optional<Row> findByOrderAndKey(UUID orderId, String key) {
        return jdbc.query("select " + COLUMNS + " from shipments where order_id = ? and idempotency_key = ?", ROW, orderId, key).stream().findFirst();
    }

    public List<Row> listForOrder(UUID orderId) {
        return jdbc.query("select " + COLUMNS + " from shipments where order_id = ? order by created_at desc, id", ROW, orderId);
    }

    public List<ItemRow> items(UUID shipmentId) {
        return jdbc.query("select order_item_id, quantity from shipment_items where shipment_id = ? order by order_item_id",
            (rs, i) -> new ItemRow(rs.getObject("order_item_id", UUID.class), rs.getInt("quantity")), shipmentId);
    }

    public boolean hasRequested(UUID orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from shipments where order_id = ? and status = 'REQUESTED')", Boolean.class, orderId));
    }

    /** Kalem başına gönderi adedi. handedOverOnly: yalnızca kargoya teslim edilenler (IN_TRANSIT, DELIVERED); aksi hâlde iptal edilmemiş hepsi. */
    public Map<UUID, Integer> quantities(UUID orderId, boolean handedOverOnly) {
        String statuses = handedOverOnly ? "('IN_TRANSIT','DELIVERED')" : "('REQUESTED','CREATED','IN_TRANSIT','DELIVERED')";
        Map<UUID, Integer> out = new HashMap<>();
        jdbc.query("select si.order_item_id, sum(si.quantity) as qty from shipment_items si join shipments s on s.id = si.shipment_id "
                + "where s.order_id = ? and s.status in " + statuses + " group by si.order_item_id",
            rs -> {
                out.put(rs.getObject("order_item_id", UUID.class), rs.getInt("qty"));
            }, orderId);
        return out;
    }

    public int countActive(UUID orderId) {
        Integer n = jdbc.queryForObject("select count(*) from shipments where order_id = ? and status <> 'CANCELLED'", Integer.class, orderId);
        return n == null ? 0 : n;
    }

    public int countNotDelivered(UUID orderId) {
        Integer n = jdbc.queryForObject("select count(*) from shipments where order_id = ? and status not in ('CANCELLED','DELIVERED')", Integer.class, orderId);
        return n == null ? 0 : n;
    }

    public int markCreated(UUID id, String providerReference, String trackingNumber, String labelUrl) {
        return jdbc.update("update shipments set status = 'CREATED', provider_reference = coalesce(?, provider_reference), "
                + "tracking_number = coalesce(?, tracking_number), label_url = coalesce(?, label_url), updated_at = now() where id = ? and status = 'REQUESTED'",
            providerReference, trackingNumber, labelUrl, id);
    }

    public int cancel(UUID id, String failureCode) {
        return jdbc.update("update shipments set status = 'CANCELLED', failure_code = ?, cancelled_at = now(), updated_at = now() "
            + "where id = ? and status in ('REQUESTED','CREATED')", failureCode, id);
    }

    public int markInTransit(UUID id) {
        return jdbc.update("update shipments set status = 'IN_TRANSIT', shipped_at = now(), updated_at = now() where id = ? and status = 'CREATED'", id);
    }

    public int markDelivered(UUID id) {
        return jdbc.update("update shipments set status = 'DELIVERED', delivered_at = now(), updated_at = now() where id = ? and status = 'IN_TRANSIT'", id);
    }

    public boolean insertEvent(String provider, String eventId, UUID shipmentId, String type, String payload) {
        return jdbc.update("insert into shipment_events (id, provider, provider_event_id, shipment_id, event_type, payload) values (?, ?, ?, ?, ?, ?) "
            + "on conflict (provider, provider_event_id) do nothing", UUID.randomUUID(), provider, eventId, shipmentId, type, payload) == 1;
    }

    public void setEventOutcome(String provider, String eventId, String outcome) {
        jdbc.update("update shipment_events set outcome = ? where provider = ? and provider_event_id = ?", outcome, provider, eventId);
    }

    public List<RecentRow> recent(int limit) {
        return jdbc.query("select s.id, o.order_number, s.status, s.tracking_number, s.created_at from shipments s "
                + "join orders o on o.id = s.order_id order by s.created_at desc, s.id limit ?",
            (rs, i) -> new RecentRow(rs.getObject("id", UUID.class), rs.getString("order_number"), rs.getString("status"),
                rs.getString("tracking_number"), instant(rs.getObject("created_at", OffsetDateTime.class))), limit);
    }
}
