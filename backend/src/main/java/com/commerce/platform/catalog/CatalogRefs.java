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
}
