package com.commerce.platform.admin.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** admin_tokens SQL erişimi (davet ve şifre sıfırlama bağlantıları). Yalnızca token'ın SHA-256 özeti saklanır. */
@Component
public class AdminTokenStore {

    public record Row(UUID id, UUID adminUserId, String purpose) {}

    private final JdbcTemplate jdbc;

    AdminTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID adminUserId, String purpose, String tokenHash, Instant expiresAt) {
        jdbc.update("insert into admin_tokens (id, admin_user_id, purpose, token_hash, expires_at) values (?, ?, ?, ?, ?)",
            UUID.randomUUID(), adminUserId, purpose, tokenHash, Timestamp.from(expiresAt));
    }

    /** Kullanılmamış eski bağlantıları geçersiz kılar (yenisi verilirken ve şifre belirlenince). */
    public void invalidateUnused(UUID adminUserId) {
        jdbc.update("update admin_tokens set consumed_at = now() where admin_user_id = ? and consumed_at is null", adminUserId);
    }

    /** Geçerli (kullanılmamış, süresi dolmamış) token'ı satırı kilitleyerek döner: aynı bağlantının eşzamanlı kullanımı sıraya girer. */
    public Optional<Row> findValidForUpdate(String tokenHash) {
        return jdbc.query("select id, admin_user_id, purpose from admin_tokens where token_hash = ? and consumed_at is null "
                + "and expires_at > now() for update",
            (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("admin_user_id", UUID.class), rs.getString("purpose")),
            tokenHash).stream().findFirst();
    }

    public void consume(UUID id) {
        jdbc.update("update admin_tokens set consumed_at = now() where id = ? and consumed_at is null", id);
    }

    public Optional<Instant> lastCreatedAt(UUID adminUserId) {
        OffsetDateTime t = jdbc.queryForObject("select max(created_at) from admin_tokens where admin_user_id = ?", OffsetDateTime.class, adminUserId);
        return Optional.ofNullable(t).map(OffsetDateTime::toInstant);
    }
}
