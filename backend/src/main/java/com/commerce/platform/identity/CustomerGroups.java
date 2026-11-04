package com.commerce.platform.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CustomerGroups {

    private final JdbcTemplate jdbc;

    CustomerGroups(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Müşterinin şu an geçerli (onaylı, süresi dolmamış) ve aktif gruplarının kodları. */
    public Set<String> activeGroupCodes(UUID customerId) {
        return new HashSet<>(jdbc.queryForList("""
            select g.code from customer_group_memberships m join customer_groups g on g.id = m.group_id
             where m.customer_id = ? and m.status = 'APPROVED' and m.valid_until > now() and g.is_active
            """, String.class, customerId));
    }

    /** Aynı koşullarla grup kimlikleri (kampanya hedef kitlesi için). */
    public Set<UUID> activeGroupIds(UUID customerId) {
        return new HashSet<>(jdbc.queryForList("""
            select m.group_id from customer_group_memberships m join customer_groups g on g.id = m.group_id
             where m.customer_id = ? and m.status = 'APPROVED' and m.valid_until > now() and g.is_active
            """, UUID.class, customerId));
    }

    public Map<String, UUID> idsByCode(Collection<String> codes) {
        Map<String, UUID> out = new HashMap<>();
        if (codes.isEmpty()) {
            return out;
        }
        jdbc.query("select id, code from customer_groups where code in (" + placeholders(codes.size()) + ")",
            rs -> {
                out.put(rs.getString("code"), rs.getObject("id", UUID.class));
            }, codes.toArray());
        return out;
    }

    public Map<UUID, String> codesById(Collection<UUID> ids) {
        Map<UUID, String> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("select id, code from customer_groups where id in (" + placeholders(ids.size()) + ")",
            rs -> {
                out.put(rs.getObject("id", UUID.class), rs.getString("code"));
            }, ids.toArray());
        return out;
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }
}
