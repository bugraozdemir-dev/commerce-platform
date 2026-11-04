package com.commerce.platform.pricing.infrastructure;

import com.commerce.platform.pricing.application.PromotionEngine.Target;
import com.commerce.platform.pricing.application.PromotionEngine.TargetType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/** promotions ve ilişkili tabloların SQL erişimi. Kullanım sayımı iptal edilmemiş siparişlere bağlı kayıtlardır. */
@Component
public class PromotionStore {

    public record PromotionRow(UUID id, String name, String description, String couponCode, boolean active, Instant startsAt,
                               Instant endsAt, int priority, boolean stackable, String effectType, Integer percentBps,
                               Long amountMinor, Long maxDiscountMinor, Long minSubtotalMinor, Integer usageLimitTotal,
                               Integer usageLimitPerCustomer, Instant createdAt) {}

    public record Limits(UUID id, Integer total, Integer perCustomer) {}

    private static final String COLUMNS = "id, name, description, coupon_code, is_active, starts_at, ends_at, priority, stackable, "
        + "effect_type, percent_bps, amount_minor, max_discount_minor, min_subtotal_minor, usage_limit_total, "
        + "usage_limit_per_customer, created_at";

    private static final String LIVE_USAGE = " from promotion_redemptions r join orders o on o.id = r.order_id "
        + "where o.status <> 'CANCELLED' and ";

    private static final RowMapper<PromotionRow> ROW = (rs, i) -> new PromotionRow(rs.getObject("id", UUID.class),
        rs.getString("name"), rs.getString("description"), rs.getString("coupon_code"), rs.getBoolean("is_active"),
        instant(rs, "starts_at"), instant(rs, "ends_at"), rs.getInt("priority"), rs.getBoolean("stackable"),
        rs.getString("effect_type"), rs.getObject("percent_bps", Integer.class), rs.getObject("amount_minor", Long.class),
        rs.getObject("max_discount_minor", Long.class), rs.getObject("min_subtotal_minor", Long.class),
        rs.getObject("usage_limit_total", Integer.class), rs.getObject("usage_limit_per_customer", Integer.class),
        instant(rs, "created_at"));

    private final JdbcTemplate jdbc;

    PromotionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }

    // ---------- okuma
    /** Kuponsuz, aktif ve tarih aralığı içindeki kampanyalar. */
    public List<PromotionRow> activeAutomatic() {
        return jdbc.query("select " + COLUMNS + " from promotions where coupon_code is null and is_active "
            + "and (starts_at is null or starts_at <= now()) and (ends_at is null or ends_at > now()) order by id", ROW);
    }

    public Optional<PromotionRow> findByCoupon(String code) {
        return jdbc.query("select " + COLUMNS + " from promotions where coupon_code = ?", ROW, code).stream().findFirst();
    }

    public Optional<PromotionRow> find(UUID id) {
        return jdbc.query("select " + COLUMNS + " from promotions where id = ?", ROW, id).stream().findFirst();
    }

    public List<PromotionRow> page(int limit, int offset) {
        return jdbc.query("select " + COLUMNS + " from promotions order by created_at desc, id limit ? offset ?", ROW, limit, offset);
    }

    public long count() {
        Long n = jdbc.queryForObject("select count(*) from promotions", Long.class);
        return n == null ? 0 : n;
    }

    public Map<UUID, Set<UUID>> groups(Collection<UUID> promotionIds) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        if (promotionIds.isEmpty()) {
            return out;
        }
        jdbc.query("select promotion_id, group_id from promotion_groups where promotion_id in (" + placeholders(promotionIds.size()) + ")",
            rs -> {
                out.computeIfAbsent(rs.getObject("promotion_id", UUID.class), k -> new HashSet<>()).add(rs.getObject("group_id", UUID.class));
            }, promotionIds.toArray());
        return out;
    }

    public Map<UUID, Set<Target>> targets(Collection<UUID> promotionIds) {
        Map<UUID, Set<Target>> out = new HashMap<>();
        if (promotionIds.isEmpty()) {
            return out;
        }
        jdbc.query("select promotion_id, target_type, target_id from promotion_targets where promotion_id in ("
                + placeholders(promotionIds.size()) + ")",
            rs -> {
                out.computeIfAbsent(rs.getObject("promotion_id", UUID.class), k -> new HashSet<>())
                    .add(new Target(TargetType.valueOf(rs.getString("target_type")), rs.getObject("target_id", UUID.class)));
            }, promotionIds.toArray());
        return out;
    }

    /** İptal edilmemiş siparişlerdeki toplam kullanım. Kaydı olmayan kampanya için 0. */
    public Map<UUID, Long> totalUsage(Collection<UUID> promotionIds) {
        Map<UUID, Long> out = new HashMap<>();
        promotionIds.forEach(id -> out.put(id, 0L));
        if (promotionIds.isEmpty()) {
            return out;
        }
        jdbc.query("select r.promotion_id, count(*) as n" + LIVE_USAGE + "r.promotion_id in (" + placeholders(promotionIds.size())
                + ") group by r.promotion_id",
            rs -> {
                out.put(rs.getObject("promotion_id", UUID.class), rs.getLong("n"));
            }, promotionIds.toArray());
        return out;
    }

    public Map<UUID, Long> customerUsage(Collection<UUID> promotionIds, UUID customerId) {
        Map<UUID, Long> out = new HashMap<>();
        promotionIds.forEach(id -> out.put(id, 0L));
        if (promotionIds.isEmpty()) {
            return out;
        }
        List<Object> args = new ArrayList<>(promotionIds);
        args.add(customerId);
        jdbc.query("select r.promotion_id, count(*) as n" + LIVE_USAGE + "r.promotion_id in (" + placeholders(promotionIds.size())
                + ") and r.customer_id = ? group by r.promotion_id",
            rs -> {
                out.put(rs.getObject("promotion_id", UUID.class), rs.getLong("n"));
            }, args.toArray());
        return out;
    }

    // ---------- yazma (yönetim)
    public void insert(PromotionRow r) {
        jdbc.update("""
            insert into promotions (id, name, description, coupon_code, is_active, starts_at, ends_at, priority, stackable,
                effect_type, percent_bps, amount_minor, max_discount_minor, min_subtotal_minor, usage_limit_total, usage_limit_per_customer)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, r.id(), r.name(), r.description(), r.couponCode(), r.active(), ts(r.startsAt()), ts(r.endsAt()), r.priority(),
            r.stackable(), r.effectType(), r.percentBps(), r.amountMinor(), r.maxDiscountMinor(), r.minSubtotalMinor(),
            r.usageLimitTotal(), r.usageLimitPerCustomer());
    }

    /** Kupon kodu değişmez; bu yüzden güncellemeye dahil değildir. */
    public int update(PromotionRow r) {
        return jdbc.update("""
            update promotions set name = ?, description = ?, is_active = ?, starts_at = ?, ends_at = ?, priority = ?, stackable = ?,
                effect_type = ?, percent_bps = ?, amount_minor = ?, max_discount_minor = ?, min_subtotal_minor = ?,
                usage_limit_total = ?, usage_limit_per_customer = ?, updated_at = now()
             where id = ?
            """, r.name(), r.description(), r.active(), ts(r.startsAt()), ts(r.endsAt()), r.priority(), r.stackable(),
            r.effectType(), r.percentBps(), r.amountMinor(), r.maxDiscountMinor(), r.minSubtotalMinor(),
            r.usageLimitTotal(), r.usageLimitPerCustomer(), r.id());
    }

    public void replaceGroups(UUID promotionId, Collection<UUID> groupIds) {
        jdbc.update("delete from promotion_groups where promotion_id = ?", promotionId);
        for (UUID groupId : groupIds) {
            jdbc.update("insert into promotion_groups (promotion_id, group_id) values (?, ?)", promotionId, groupId);
        }
    }

    public void replaceTargets(UUID promotionId, Collection<Target> targets) {
        jdbc.update("delete from promotion_targets where promotion_id = ?", promotionId);
        for (Target t : targets) {
            jdbc.update("insert into promotion_targets (promotion_id, target_type, target_id) values (?, ?, ?)",
                promotionId, t.type().name(), t.id());
        }
    }

    // ---------- kullanım (sipariş onayı)
    /** Satırları kimlik sırasıyla kilitler (kilitlenme olmasın). */
    public List<Limits> lockForRedeem(Collection<UUID> ids) {
        return jdbc.query("select id, usage_limit_total, usage_limit_per_customer from promotions where id in ("
                + placeholders(ids.size()) + ") order by id for update",
            (rs, i) -> new Limits(rs.getObject("id", UUID.class), rs.getObject("usage_limit_total", Integer.class),
                rs.getObject("usage_limit_per_customer", Integer.class)),
            ids.toArray());
    }

    public void insertRedemption(UUID orderId, UUID promotionId, UUID customerId, long discountMinor) {
        jdbc.update("insert into promotion_redemptions (id, promotion_id, order_id, customer_id, discount_minor) values (?, ?, ?, ?, ?)",
            UUID.randomUUID(), promotionId, orderId, customerId, discountMinor);
    }
}
