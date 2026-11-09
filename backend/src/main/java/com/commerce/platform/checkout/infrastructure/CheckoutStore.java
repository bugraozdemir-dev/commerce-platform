package com.commerce.platform.checkout.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** checkout_sessions SQL erişimi. */
@Component
public class CheckoutStore {

    public record Row(UUID id, UUID customerId, String guestKeyHash, String status, String contactEmail,
                      String shippingAddress, String billingAddress, String shippingMethodCode, String couponCode,
                      String quote, String quoteHash, long totalMinor, String currency, Instant expiresAt, Instant createdAt,
                      String distanceSalesVersion, Instant distanceSalesAcceptedAt, String consentIp) {}

    private static final String COLUMNS = "id, customer_id, guest_key_hash, status, contact_email, "
        + "shipping_address::text as shipping_address, billing_address::text as billing_address, shipping_method_code, coupon_code, "
        + "quote::text as quote, quote_hash, total_minor, currency, expires_at, created_at, "
        + "distance_sales_version, distance_sales_accepted_at, consent_ip";

    private static final RowMapper<Row> ROW = (rs, i) -> {
        OffsetDateTime accepted = rs.getObject("distance_sales_accepted_at", OffsetDateTime.class);
        return new Row(rs.getObject("id", UUID.class),
            rs.getObject("customer_id", UUID.class), rs.getString("guest_key_hash"), rs.getString("status"),
            rs.getString("contact_email"), rs.getString("shipping_address"), rs.getString("billing_address"),
            rs.getString("shipping_method_code"), rs.getString("coupon_code"), rs.getString("quote"), rs.getString("quote_hash"),
            rs.getLong("total_minor"), rs.getString("currency"),
            rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
            rs.getString("distance_sales_version"), accepted == null ? null : accepted.toInstant(), rs.getString("consent_ip"));
    };

    private final JdbcTemplate jdbc;

    CheckoutStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Aynı sahibin eşzamanlı oturum oluşturmalarını sıraya sokar (işlem sonunda kilit kalkar). */
    public void lockOwner(String ownerKey) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, ownerKey);
    }

    /** Sahibin teklifli (QUOTED) oturumlarını EXPIRED yapar. */
    public int expireActive(UUID customerId, String guestKeyHash) {
        return customerId != null
            ? jdbc.update("update checkout_sessions set status = 'EXPIRED', updated_at = now() "
            + "where customer_id = ? and status = 'QUOTED'", customerId)
            : jdbc.update("update checkout_sessions set status = 'EXPIRED', updated_at = now() "
            + "where guest_key_hash = ? and status = 'QUOTED'", guestKeyHash);
    }

    public UUID insert(UUID customerId, String guestKeyHash, String email, String shippingJson, String billingJson,
                       String shippingMethodCode, String couponCode, String quoteJson, String quoteHash, long totalMinor,
                       String currency, int ttlSeconds, String distanceSalesVersion, String consentIp) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into checkout_sessions (id, customer_id, guest_key_hash, status, contact_email, shipping_address,
                billing_address, shipping_method_code, coupon_code, quote, quote_hash, total_minor, currency, expires_at,
                distance_sales_version, distance_sales_accepted_at, consent_ip)
            values (?, ?, ?, 'QUOTED', ?, ?::jsonb, ?::jsonb, ?, ?, ?::jsonb, ?, ?, ?, now() + make_interval(secs => ?), ?, now(), ?)
            """, id, customerId, guestKeyHash, email, shippingJson, billingJson, shippingMethodCode, couponCode, quoteJson,
            quoteHash, totalMinor, currency, (double) ttlSeconds, distanceSalesVersion, consentIp);
        return id;
    }

    /** Yalnızca sahibine ait oturum: customerId doluysa ona göre, değilse misafir anahtarının özetine göre. */
    public Optional<Row> find(UUID id, UUID customerId, String guestKeyHash) {
        String ownerColumn = customerId != null ? "customer_id" : "guest_key_hash";
        Object owner = customerId != null ? customerId : guestKeyHash;
        return jdbc.query("select " + COLUMNS + " from checkout_sessions where id = ? and " + ownerColumn + " = ?",
            ROW, id, owner).stream().findFirst();
    }

    /** Onay sırasında oturum satırını kilitler: aynı oturumun eşzamanlı onayları sıraya girer. */
    public Optional<Row> findForUpdate(UUID id, UUID customerId, String guestKeyHash) {
        String ownerColumn = customerId != null ? "customer_id" : "guest_key_hash";
        Object owner = customerId != null ? customerId : guestKeyHash;
        return jdbc.query("select " + COLUMNS + " from checkout_sessions where id = ? and " + ownerColumn + " = ? for update",
            ROW, id, owner).stream().findFirst();
    }

    public int expireIfDue(UUID id) {
        return jdbc.update("update checkout_sessions set status = 'EXPIRED', updated_at = now() "
            + "where id = ? and status = 'QUOTED' and expires_at <= now()", id);
    }

    public int markProcessing(UUID id) {
        return jdbc.update("update checkout_sessions set status = 'PROCESSING', updated_at = now() where id = ? and status = 'QUOTED'", id);
    }

    /** Ödeme tamamlandı: yalnızca PROCESSING oturum COMPLETED olur (ADR-0026). */
    public int completeIfProcessing(UUID id) {
        return jdbc.update("update checkout_sessions set status = 'COMPLETED', updated_at = now() where id = ? and status = 'PROCESSING'", id);
    }

    /** Ödenmemiş sipariş iptal edildi: yalnızca PROCESSING oturum FAILED olur. COMPLETED oturuma dokunulmaz. */
    public int failIfProcessing(UUID id) {
        return jdbc.update("update checkout_sessions set status = 'FAILED', updated_at = now() where id = ? and status = 'PROCESSING'", id);
    }
}
