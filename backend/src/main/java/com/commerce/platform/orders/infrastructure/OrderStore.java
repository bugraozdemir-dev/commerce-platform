package com.commerce.platform.orders.infrastructure;

import com.commerce.platform.orders.OrderSnapshot;
import com.commerce.platform.orders.PlaceOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** orders, order_items, order_discounts, order_status_history ve order_access_tokens SQL erişimi. */
@Component
public class OrderStore {

    public record Row(UUID id, String orderNumber, UUID checkoutSessionId, UUID customerId, String contactEmail,
                      String status, String currency, long itemsSubtotalMinor, long discountMinor, long shippingMinor,
                      long totalMinor, long taxIncludedMinor, String taxBreakdown, String shippingCode,
                      String shippingName, String carrierCode, BigDecimal shippingTaxRate, long shippingTaxMinor,
                      int daysMin, int daysMax, String shippingAddress, String billingAddress,
                      Instant reservationExpiresAt, Instant paymentStartedAt, Instant createdAt) {}

    public record ItemRow(UUID variantId, UUID productId, String productName, String variantName, String sku,
                          String attributes, int quantity, long listUnitPriceMinor, long unitPriceMinor,
                          long discountMinor, long lineTotalMinor, BigDecimal taxRate, long lineTaxMinor) {}
    public record ItemRef(UUID id, UUID variantId, String sku, String productName, String variantName, int quantity, long lineTotalMinor) {}
    public record SummaryRow(String orderNumber, String status, Instant createdAt, long totalMinor, String currency,
                             long itemCount) {}

    private static final String COLUMNS = "id, order_number, checkout_session_id, customer_id, contact_email, status, currency, "
        + "items_subtotal_minor, discount_minor, shipping_minor, total_minor, tax_included_minor, "
        + "tax_breakdown::text as tax_breakdown, shipping_method_code, shipping_method_name, carrier_code, "
        + "shipping_tax_rate_percent, shipping_tax_minor, estimated_days_min, estimated_days_max, "
        + "shipping_address::text as shipping_address, billing_address::text as billing_address, "
        + "reservation_expires_at, payment_started_at, created_at";

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("order_number"),
        rs.getObject("checkout_session_id", UUID.class), rs.getObject("customer_id", UUID.class), rs.getString("contact_email"),
        rs.getString("status"), rs.getString("currency"), rs.getLong("items_subtotal_minor"), rs.getLong("discount_minor"),
        rs.getLong("shipping_minor"), rs.getLong("total_minor"), rs.getLong("tax_included_minor"), rs.getString("tax_breakdown"),
        rs.getString("shipping_method_code"), rs.getString("shipping_method_name"), rs.getString("carrier_code"),
        rs.getBigDecimal("shipping_tax_rate_percent"), rs.getLong("shipping_tax_minor"), rs.getInt("estimated_days_min"),
        rs.getInt("estimated_days_max"), rs.getString("shipping_address"), rs.getString("billing_address"),
        instant(rs, "reservation_expires_at"), instant(rs, "payment_started_at"), instant(rs, "created_at"));

    private static final RowMapper<ItemRow> ITEM = (rs, i) -> new ItemRow(rs.getObject("variant_id", UUID.class),
        rs.getObject("product_id", UUID.class), rs.getString("product_name"), rs.getString("variant_name"), rs.getString("sku"),
        rs.getString("attributes"), rs.getInt("quantity"), rs.getLong("list_unit_price_minor"), rs.getLong("unit_price_minor"),
        rs.getLong("discount_minor"), rs.getLong("line_total_minor"), rs.getBigDecimal("tax_rate_percent"), rs.getLong("line_tax_minor"));

    private final JdbcTemplate jdbc;

    OrderStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    // ---------- yazma
    public long nextNumber() {
        Long n = jdbc.queryForObject("select nextval('order_number_seq')", Long.class);
        return n == null ? 0 : n;
    }

    public void insertOrder(UUID id, String number, PlaceOrder c, String taxBreakdownJson, String shippingAddressJson,
                            String billingAddressJson) {
        OrderSnapshot.Totals t = c.totals();
        OrderSnapshot.Shipping s = c.shipping();
        OrderSnapshot.Consent consent = c.consent();
        jdbc.update("""
            insert into orders (id, order_number, checkout_session_id, customer_id, contact_email, status, currency,
                items_subtotal_minor, discount_minor, shipping_minor, total_minor, tax_included_minor, tax_breakdown,
                shipping_method_code, shipping_method_name, carrier_code, shipping_tax_rate_percent, shipping_tax_minor,
                estimated_days_min, estimated_days_max, shipping_address, billing_address,
                distance_sales_version, distance_sales_accepted_at, consent_ip)
            values (?, ?, ?, ?, ?, 'PENDING_PAYMENT', ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
            """, id, number, c.checkoutSessionId(), c.customerId(), c.contactEmail(), t.currency(), t.itemsSubtotalMinor(),
            t.discountMinor(), t.shippingMinor(), t.totalMinor(), t.taxIncludedMinor(), taxBreakdownJson, s.code(), s.name(),
            s.carrierCode(), s.taxRatePercent(), s.taxMinor(), s.estimatedDaysMin(), s.estimatedDaysMax(),
            shippingAddressJson, billingAddressJson, consent == null ? null : consent.distanceSalesVersion(),
            consent == null || consent.acceptedAt() == null ? null : java.sql.Timestamp.from(consent.acceptedAt()),
            consent == null ? null : consent.ip());
    }

    public void insertItem(UUID orderId, int lineNo, OrderSnapshot.Item i, String attributesJson) {
        jdbc.update("""
            insert into order_items (id, order_id, line_no, variant_id, product_id, product_name, variant_name, sku, attributes,
                quantity, list_unit_price_minor, unit_price_minor, discount_minor, line_total_minor, tax_rate_percent, line_tax_minor)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), orderId, lineNo, i.variantId(), i.productId(), i.productName(), i.variantName(), i.sku(),
            attributesJson, i.quantity(), i.listUnitPriceMinor(), i.unitPriceMinor(), i.discountMinor(), i.lineTotalMinor(),
            i.taxRatePercent(), i.lineTaxMinor());
    }

    public void insertDiscount(UUID orderId, int seq, OrderSnapshot.Discount d) {
        jdbc.update("insert into order_discounts (id, order_id, seq, promotion_id, promotion_name, coupon_code, discount_minor) "
            + "values (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), orderId, seq, d.promotionId(), d.name(), d.couponCode(), d.discountMinor());
    }

    public void addHistory(UUID orderId, String from, String to, String reason, String actorType, UUID actorId) {
        jdbc.update("insert into order_status_history (id, order_id, from_status, to_status, reason, actor_type, actor_id) "
            + "values (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), orderId, from, to, reason, actorType, actorId);
    }

    public void setReservationExpiry(UUID orderId, Instant expiresAt) {
        jdbc.update("update orders set reservation_expires_at = ?, updated_at = now() where id = ?",
            expiresAt == null ? null : java.sql.Timestamp.from(expiresAt), orderId);
    }

    public void insertToken(UUID orderId, String tokenHash) {
        jdbc.update("insert into order_access_tokens (id, order_id, token_hash) values (?, ?, ?)", UUID.randomUUID(), orderId, tokenHash);
    }

    /** Atomik: yalnızca ödeme bekleyen ve ödemesi başlamamış sipariş iptal edilir. Dönüş: güncellenen satır sayısı. */
    public int cancelIfPending(UUID id, String reason) {
        return jdbc.update("update orders set status = 'CANCELLED', cancelled_at = now(), cancel_reason = ?, updated_at = now() "
            + "where id = ? and status = 'PENDING_PAYMENT' and payment_started_at is null", reason, id);
    }

    // ---------- okuma
    public Optional<Row> findById(UUID id) {
        return jdbc.query("select " + COLUMNS + " from orders where id = ?", ROW, id).stream().findFirst();
    }

    public Optional<Row> findByCheckoutSession(UUID sessionId) {
        return jdbc.query("select " + COLUMNS + " from orders where checkout_session_id = ?", ROW, sessionId).stream().findFirst();
    }

    /** Yalnızca müşterinin KENDİ siparişi. */
    public Optional<Row> findForCustomer(String number, UUID customerId) {
        return jdbc.query("select " + COLUMNS + " from orders where order_number = ? and customer_id = ?", ROW, number, customerId)
            .stream().findFirst();
    }

    /** Numara ve anahtar birlikte eşleşmeli. */
    public Optional<Row> findForGuest(String number, String tokenHash) {
        return jdbc.query("select " + COLUMNS + " from orders where order_number = ? "
            + "and id in (select order_id from order_access_tokens where token_hash = ?)", ROW, number, tokenHash).stream().findFirst();
    }

    public List<ItemRow> items(UUID orderId) {
        return jdbc.query("select variant_id, product_id, product_name, variant_name, sku, attributes::text as attributes, quantity, "
            + "list_unit_price_minor, unit_price_minor, discount_minor, line_total_minor, tax_rate_percent, line_tax_minor "
            + "from order_items where order_id = ? order by line_no", ITEM, orderId);
    }

    public List<OrderSnapshot.Discount> discounts(UUID orderId) {
        return jdbc.query("select promotion_id, promotion_name, coupon_code, discount_minor from order_discounts "
                + "where order_id = ? order by seq",
            (rs, i) -> new OrderSnapshot.Discount(rs.getObject("promotion_id", UUID.class), rs.getString("promotion_name"),
                rs.getString("coupon_code"), rs.getLong("discount_minor")), orderId);
    }

    public List<SummaryRow> summaries(UUID customerId, int limit, int offset) {
        return jdbc.query("select o.order_number, o.status, o.created_at, o.total_minor, o.currency, "
                + "(select coalesce(sum(i.quantity), 0) from order_items i where i.order_id = o.id) as item_count "
                + "from orders o where o.customer_id = ? order by o.created_at desc, o.id limit ? offset ?",
            (rs, n) -> new SummaryRow(rs.getString("order_number"), rs.getString("status"), instant(rs, "created_at"),
                rs.getLong("total_minor"), rs.getString("currency"), rs.getLong("item_count")),
            customerId, limit, offset);
    }

    public long countForCustomer(UUID customerId) {
        Long n = jdbc.queryForObject("select count(*) from orders where customer_id = ?", Long.class, customerId);
        return n == null ? 0 : n;
    }

    // ---------- zaman aşımı işi
    public List<UUID> dueIds(int limit) {
        return jdbc.queryForList("select id from orders where status = 'PENDING_PAYMENT' and payment_started_at is null "
            + "and reservation_expires_at <= now() order by reservation_expires_at limit ?", UUID.class, limit);
    }

    /** Hâlâ iptal edilmesi gerekiyorsa satırı kilitleyerek döner; başka işlem tutuyorsa atlanır. */
    public Optional<Row> lockDue(UUID id) {
        return jdbc.query("select " + COLUMNS + " from orders where id = ? and status = 'PENDING_PAYMENT' "
            + "and payment_started_at is null and reservation_expires_at <= now() for update skip locked", ROW, id).stream().findFirst();
    }

    // ---------- ödeme akışı için (OrderPayments)
    /** Satırı kilitleyerek okur: aynı siparişin eşzamanlı ödeme/iptal işlemleri sıraya girer. */
    public Optional<Row> lockById(UUID id) {
        return jdbc.query("select " + COLUMNS + " from orders where id = ? for update", ROW, id).stream().findFirst();
    }

    public int markPaymentStarted(UUID id) {
        return jdbc.update("update orders set payment_started_at = coalesce(payment_started_at, now()), updated_at = now() "
            + "where id = ? and status = 'PENDING_PAYMENT'", id);
    }

    public int clearPaymentStarted(UUID id) {
        return jdbc.update("update orders set payment_started_at = null, updated_at = now() "
            + "where id = ? and status = 'PENDING_PAYMENT'", id);
    }

    /** Atomik: yalnızca ödeme bekleyen sipariş onaylanır. */
    public int confirmIfPending(UUID id) {
        return jdbc.update("update orders set status = 'CONFIRMED', updated_at = now() where id = ? and status = 'PENDING_PAYMENT'", id);
    }

    // ---------- admin / iade akışı
    public Optional<Row> findByNumber(String number) {
        return jdbc.query("select " + COLUMNS + " from orders where order_number = ?", ROW, number).stream().findFirst();
    }

    public List<ItemRef> itemRefs(UUID orderId) {
        return jdbc.query("select id, variant_id, sku, product_name, variant_name, quantity, line_total_minor "
                + "from order_items where order_id = ? order by line_no",
            (rs, i) -> new ItemRef(rs.getObject("id", UUID.class), rs.getObject("variant_id", UUID.class), rs.getString("sku"),
                rs.getString("product_name"), rs.getString("variant_name"), rs.getInt("quantity"), rs.getLong("line_total_minor")),
            orderId);
    }

    /** Atomik: yalnızca onaylanmış (ödemesi alınmış) sipariş iptal edilir. */
    public int cancelConfirmed(UUID id, String reason) {
        return jdbc.update("update orders set status = 'CANCELLED', cancelled_at = now(), cancel_reason = ?, updated_at = now() "
            + "where id = ? and status = 'CONFIRMED'", reason, id);
    }

    // ---------- admin okuma (3f)
    public record AdminSummaryRow(String orderNumber, String status, Instant createdAt, String contactEmail, long totalMinor,
                                  String currency, boolean registered, long itemCount) {}

    public record AdminItemRow(UUID id, ItemRow item) {}

    public record HistoryRow(String fromStatus, String toStatus, String reason, String actorType, UUID actorId, Instant createdAt) {}

    public record ExtraRow(String distanceSalesVersion, Instant distanceSalesAcceptedAt, String consentIp, String cancelReason) {}

    private static final String ADMIN_FILTER = "where (?::text is null or o.status = ?::text) "
        + "and (?::text is null or o.order_number ilike ?::text escape '\\' or o.contact_email ilike ?::text escape '\\') ";

    public List<AdminSummaryRow> adminSummaries(String status, String likePattern, int limit, int offset) {
        return jdbc.query("select o.order_number, o.status, o.created_at, o.contact_email, o.total_minor, o.currency, "
                + "(o.customer_id is not null) as registered, "
                + "(select coalesce(sum(i.quantity), 0) from order_items i where i.order_id = o.id) as item_count "
                + "from orders o " + ADMIN_FILTER + "order by o.created_at desc, o.id limit ? offset ?",
            (rs, n) -> new AdminSummaryRow(rs.getString("order_number"), rs.getString("status"), instant(rs, "created_at"),
                rs.getString("contact_email"), rs.getLong("total_minor"), rs.getString("currency"), rs.getBoolean("registered"),
                rs.getLong("item_count")),
            status, status, likePattern, likePattern, likePattern, limit, offset);
    }

    public long countAdmin(String status, String likePattern) {
        Long n = jdbc.queryForObject("select count(*) from orders o " + ADMIN_FILTER, Long.class,
            status, status, likePattern, likePattern, likePattern);
        return n == null ? 0 : n;
    }

    public List<AdminItemRow> adminItems(UUID orderId) {
        return jdbc.query("select id, variant_id, product_id, product_name, variant_name, sku, attributes::text as attributes, quantity, "
                + "list_unit_price_minor, unit_price_minor, discount_minor, line_total_minor, tax_rate_percent, line_tax_minor "
                + "from order_items where order_id = ? order by line_no",
            (rs, i) -> new AdminItemRow(rs.getObject("id", UUID.class), ITEM.mapRow(rs, i)), orderId);
    }

    public List<HistoryRow> history(UUID orderId) {
        return jdbc.query("select from_status, to_status, reason, actor_type, actor_id, created_at from order_status_history "
                + "where order_id = ? order by created_at, id",
            (rs, i) -> new HistoryRow(rs.getString("from_status"), rs.getString("to_status"), rs.getString("reason"),
                rs.getString("actor_type"), rs.getObject("actor_id", UUID.class), instant(rs, "created_at")), orderId);
    }

    public Optional<ExtraRow> extra(UUID orderId) {
        return jdbc.query("select distance_sales_version, distance_sales_accepted_at, consent_ip, cancel_reason from orders where id = ?",
            (rs, i) -> new ExtraRow(rs.getString("distance_sales_version"), instant(rs, "distance_sales_accepted_at"),
                rs.getString("consent_ip"), rs.getString("cancel_reason")), orderId).stream().findFirst();
    }

    /** Atomik durum geçişi: yalnızca beklenen önceki durumdaysa uygulanır. */
    public int transition(UUID id, String from, String to) {
        return jdbc.update("update orders set status = ?, updated_at = now() where id = ? and status = ?", to, id, from);
    }
}
