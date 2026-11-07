package com.commerce.platform.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Diğer modüllerin katalog kayıtlarının var olup olmadığını doğrulama noktası. */
@Service
public class CatalogRefs {

    public enum Kind { BRAND, CATEGORY, PRODUCT, VARIANT }

    private final JdbcTemplate jdbc;

    CatalogRefs(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Verilen kimliklerden veritabanında BULUNMAYANLAR. */
    public Set<UUID> missing(Kind kind, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        String table = switch (kind) {
            case BRAND -> "brands";
            case CATEGORY -> "categories";
            case PRODUCT -> "products";
            case VARIANT -> "product_variants";
        };
        Set<UUID> found = new HashSet<>(jdbc.queryForList("select id from " + table + " where id in ("
            + String.join(",", Collections.nCopies(ids.size(), "?")) + ")", UUID.class, ids.toArray()));
        Set<UUID> missing = new HashSet<>(ids);
        missing.removeAll(found);
        return missing;
    }

    /** Kimlik -> görünen ad (hedef listelerinde gösterim için). Bulunamayanlar sonuçta yer almaz. */
    public Map<UUID, String> names(Kind kind, Collection<UUID> ids) {
        Map<UUID, String> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        String sql = switch (kind) {
            case BRAND -> "select id, name from brands where id in (" + in + ")";
            case CATEGORY -> "select id, name from categories where id in (" + in + ")";
            case PRODUCT -> "select id, name from products where id in (" + in + ")";
            case VARIANT -> "select v.id, v.sku || ' · ' || p.name || ' · ' || v.name as name "
                + "from product_variants v join products p on p.id = v.product_id where v.id in (" + in + ")";
        };
        jdbc.query(sql, rs -> {
            out.put(rs.getObject("id", UUID.class), rs.getString("name"));
        }, ids.toArray());
        return out;
    }
}
