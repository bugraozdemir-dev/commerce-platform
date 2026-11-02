package com.commerce.platform.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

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
}
