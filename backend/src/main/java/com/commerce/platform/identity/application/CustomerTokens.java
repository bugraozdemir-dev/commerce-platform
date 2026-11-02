package com.commerce.platform.identity.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;

/** Tek kullanımlık, süreli hesap token'ları. Veritabanında yalnızca SHA-256 özeti saklanır. */
@Component
class CustomerTokens {

    static final String VERIFY = "EMAIL_VERIFY";
    static final String RESET = "PASSWORD_RESET";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;

    CustomerTokens(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Yeni token üretir (düz hâli yalnızca burada döner), aynı amaçlı eski kullanılmamışları geçersiz kılar. */
    String issue(UUID customerId, String purpose, Duration ttl) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("update customer_tokens set consumed_at = now() where customer_id = ? and purpose = ? and consumed_at is null",
            customerId, purpose);
        jdbc.update("insert into customer_tokens (id, customer_id, purpose, token_hash, expires_at) "
                + "values (?, ?, ?, ?, now() + make_interval(secs => ?))",
            UUID.randomUUID(), customerId, purpose, hash(token), (double) ttl.toSeconds());
        return token;
    }

    /** Atomik: geçerli ve kullanılmamışsa tek seferde "kullanıldı" yapar; iki istek aynı token'ı kullanamaz. */
    Optional<UUID> consume(String token, String purpose) {
        if (token == null || !token.matches("^[A-Za-z0-9_-]{43}$")) {
            return Optional.empty();
        }
        List<UUID> ids = jdbc.query("""
            update customer_tokens set consumed_at = now()
             where token_hash = ? and purpose = ? and consumed_at is null and expires_at > now()
            returning customer_id
            """, (rs, i) -> rs.getObject("customer_id", UUID.class), hash(token), purpose);
        return ids.stream().findFirst();
    }

    int countRecent(UUID customerId, String purpose, Duration window) {
        Integer n = jdbc.queryForObject("select count(*) from customer_tokens where customer_id = ? and purpose = ? "
            + "and created_at > now() - make_interval(secs => ?)", Integer.class, customerId, purpose, (double) window.toSeconds());
        return n == null ? 0 : n;
    }

    void revokeAll(UUID customerId) {
        jdbc.update("update customer_tokens set consumed_at = now() where customer_id = ? and consumed_at is null", customerId);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
