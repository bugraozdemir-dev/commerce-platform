package com.commerce.platform.identity.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** customer_groups ve customer_group_memberships SQL erişimi. Durum geçişleri tek atomik UPDATE'tir. */
@Component
public class MembershipStore {

    public record Group(UUID id, String code, String name, String description, int validityDays, boolean active) {}

    public record MineRow(UUID id, String groupCode, String groupName, String status, Instant appliedAt,
                          Instant validUntil, Instant decidedAt, String rejectionReason) {}

    /** Karar sonucu: belge silme ve e-posta için gereken bilgiler. */
    public record Decision(UUID membershipId, UUID customerId, String groupName, String documentKey, Instant validUntil) {}

    public record DocRef(String key, String contentType) {}

    public record ReviewRow(UUID id, String status, Instant appliedAt, Instant decidedAt, Instant validUntil,
                            String groupCode, String groupName, UUID customerId, String customerEmail,
                            String customerName, boolean hasDocument) {}

    private static final String EFFECTIVE_STATUS =
        "case when m.status = 'APPROVED' and m.valid_until <= now() then 'EXPIRED' else m.status end";

    private static final RowMapper<Group> GROUP = (rs, i) -> new Group(rs.getObject("id", UUID.class),
        rs.getString("code"), rs.getString("name"), rs.getString("description"), rs.getInt("validity_days"),
        rs.getBoolean("is_active"));

    private static final RowMapper<Decision> DECISION = (rs, i) -> new Decision(rs.getObject("id", UUID.class),
        rs.getObject("customer_id", UUID.class), rs.getString("name"), rs.getString("document_key"), ts(rs, "valid_until"));

    private static final RowMapper<MineRow> MINE = (rs, i) -> new MineRow(rs.getObject("id", UUID.class),
        rs.getString("code"), rs.getString("name"), rs.getString("status"), ts(rs, "applied_at"),
        ts(rs, "valid_until"), ts(rs, "decided_at"), rs.getString("rejection_reason"));

    private final JdbcTemplate jdbc;

    MembershipStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    // ---------- gruplar
    public List<Group> groups(boolean onlyActive) {
        return jdbc.query("select id, code, name, description, validity_days, is_active from customer_groups"
            + (onlyActive ? " where is_active" : "") + " order by name", GROUP);
    }

    public Optional<Group> findActiveGroupByCode(String code) {
        return jdbc.query("select id, code, name, description, validity_days, is_active from customer_groups "
            + "where code = ? and is_active", GROUP, code).stream().findFirst();
    }

    public boolean groupCodeExists(String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from customer_groups where code = ?)", Boolean.class, code));
    }

    public Group insertGroup(String code, String name, String description, int validityDays, boolean active) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into customer_groups (id, code, name, description, validity_days, is_active) values (?,?,?,?,?,?)",
            id, code, name, description, validityDays, active);
        return new Group(id, code, name, description, validityDays, active);
    }

    public Optional<Group> updateGroup(UUID id, String name, String description, int validityDays, boolean active) {
        return jdbc.query("""
            update customer_groups set name = ?, description = ?, validity_days = ?, is_active = ?, updated_at = now()
             where id = ? returning id, code, name, description, validity_days, is_active
            """, GROUP, name, description, validityDays, active, id).stream().findFirst();
    }

    // ---------- başvuru
    /** Süresi dolmuş onaylı üyeliği EXPIRED yapar (yeni başvuruya yer açar). */
    public int expireStale(UUID customerId, UUID groupId) {
        return jdbc.update("update customer_group_memberships set status = 'EXPIRED', updated_at = now() "
            + "where customer_id = ? and group_id = ? and status = 'APPROVED' and valid_until <= now()", customerId, groupId);
    }

    /** Açık üyelik durumu: PENDING, geçerli APPROVED ya da boş. */
    public Optional<String> openStatus(UUID customerId, UUID groupId) {
        return jdbc.queryForList("""
            select status from customer_group_memberships
             where customer_id = ? and group_id = ?
               and (status = 'PENDING' or (status = 'APPROVED' and valid_until > now()))
            """, String.class, customerId, groupId).stream().findFirst();
    }

    public UUID insertPending(UUID customerId, UUID groupId, String documentKey, String contentType, int size) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into customer_group_memberships (id, customer_id, group_id, status, document_key, "
                + "document_content_type, document_size) values (?, ?, ?, 'PENDING', ?, ?, ?)",
            id, customerId, groupId, documentKey, contentType, size);
        return id;
    }

    public List<MineRow> mine(UUID customerId) {
        return jdbc.query("select m.id, g.code, g.name, " + EFFECTIVE_STATUS + " as status, m.applied_at, m.valid_until, "
            + "m.decided_at, m.rejection_reason from customer_group_memberships m join customer_groups g on g.id = m.group_id "
            + "where m.customer_id = ? order by m.applied_at desc", MINE, customerId);
    }

    public Optional<MineRow> findMine(UUID id, UUID customerId) {
        return jdbc.query("select m.id, g.code, g.name, " + EFFECTIVE_STATUS + " as status, m.applied_at, m.valid_until, "
            + "m.decided_at, m.rejection_reason from customer_group_memberships m join customer_groups g on g.id = m.group_id "
            + "where m.id = ? and m.customer_id = ?", MINE, id, customerId).stream().findFirst();
    }

    /** Müşteri geri çekme: yalnızca kendi PENDING başvurusu. Dönüş: belge anahtarı (belge yoksa null). */
    public Optional<String> withdraw(UUID id, UUID customerId) {
        record Row(String key) {}
        return jdbc.query("""
            update customer_group_memberships set status = 'WITHDRAWN', decided_at = now(), updated_at = now()
             where id = ? and customer_id = ? and status = 'PENDING' returning document_key
            """, (rs, i) -> new Row(rs.getString("document_key")), id, customerId).stream().findFirst().map(Row::key);
    }

    // ---------- inceleme (admin)
    public Optional<Decision> approve(UUID id, UUID adminId) {
        return jdbc.query("""
            update customer_group_memberships m
               set status = 'APPROVED', decided_by = ?, decided_at = now(), rejection_reason = null,
                   valid_until = now() + g.validity_days * interval '1 day', updated_at = now()
              from customer_groups g
             where m.group_id = g.id and m.id = ? and m.status = 'PENDING'
            returning m.id, m.customer_id, m.document_key, m.valid_until, g.name
            """, DECISION, adminId, id).stream().findFirst();
    }

    public Optional<Decision> reject(UUID id, UUID adminId, String reason) {
        return jdbc.query("""
            update customer_group_memberships m
               set status = 'REJECTED', decided_by = ?, decided_at = now(), rejection_reason = ?, updated_at = now()
              from customer_groups g
             where m.group_id = g.id and m.id = ? and m.status = 'PENDING'
            returning m.id, m.customer_id, m.document_key, m.valid_until, g.name
            """, DECISION, adminId, reason, id).stream().findFirst();
    }

    public Optional<Decision> revoke(UUID id, UUID adminId, String reason) {
        return jdbc.query("""
            update customer_group_memberships m
               set status = 'REVOKED', decided_by = ?, decided_at = now(), rejection_reason = ?, updated_at = now()
              from customer_groups g
             where m.group_id = g.id and m.id = ? and m.status = 'APPROVED'
            returning m.id, m.customer_id, m.document_key, m.valid_until, g.name
            """, DECISION, adminId, reason, id).stream().findFirst();
    }

    public boolean exists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from customer_group_memberships where id = ?)", Boolean.class, id));
    }

    /** Yalnızca karara bağlanmamış (PENDING) başvurunun belgesi görüntülenebilir. */
    public Optional<DocRef> pendingDocument(UUID id) {
        return jdbc.query("select document_key, document_content_type from customer_group_memberships "
                + "where id = ? and status = 'PENDING' and document_key is not null",
            (rs, i) -> new DocRef(rs.getString("document_key"), rs.getString("document_content_type")), id).stream().findFirst();
    }

    public List<ReviewRow> review(String status, int limit, int offset) {
        return jdbc.query("select m.id, " + EFFECTIVE_STATUS + " as status, m.applied_at, m.decided_at, m.valid_until, "
                + "g.code, g.name as group_name, c.id as customer_id, c.email, c.first_name || ' ' || c.last_name as customer_name, "
                + "(m.document_key is not null) as has_document "
                + "from customer_group_memberships m join customer_groups g on g.id = m.group_id "
                + "join customers c on c.id = m.customer_id "
                + "where (?::text is null or m.status = ?::text) order by m.applied_at desc, m.id limit ? offset ?",
            (rs, i) -> new ReviewRow(rs.getObject("id", UUID.class), rs.getString("status"), ts(rs, "applied_at"),
                ts(rs, "decided_at"), ts(rs, "valid_until"), rs.getString("code"), rs.getString("group_name"),
                rs.getObject("customer_id", UUID.class), rs.getString("email"), rs.getString("customer_name"),
                rs.getBoolean("has_document")),
            status, status, limit, offset);
    }

    public long countReview(String status) {
        Long n = jdbc.queryForObject("select count(*) from customer_group_memberships m "
            + "where (?::text is null or m.status = ?::text)", Long.class, status, status);
        return n == null ? 0 : n;
    }
}
