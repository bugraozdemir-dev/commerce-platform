package com.commerce.platform.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Kampanya hedeflemesi için varyantın ürün, marka ve kategori bilgisi. Kategori kümesi ATALARI da içerir (üst kategori hedefi alt dalı kapsar). */
@Service
public class CatalogTargeting {

    public record Targeting(UUID variantId, UUID productId, UUID brandId, Set<UUID> categoryIds) {}

    private final JdbcTemplate jdbc;

    CatalogTargeting(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Targeting> forVariants(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> productOf = new HashMap<>();
        Map<UUID, UUID> brandOf = new HashMap<>();
        jdbc.query("select v.id, v.product_id, p.brand_id from product_variants v join products p on p.id = v.product_id "
                + "where v.id in (" + placeholders(variantIds.size()) + ")",
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                productOf.put(id, rs.getObject("product_id", UUID.class));
                UUID brand = rs.getObject("brand_id", UUID.class);
                if (brand != null) {
                    brandOf.put(id, brand);
                }
            }, variantIds.toArray());

        Set<UUID> productIds = new HashSet<>(productOf.values());
        Map<UUID, Set<UUID>> categoriesOfProduct = new HashMap<>();
        if (!productIds.isEmpty()) {
            jdbc.query("""
                with recursive anc(product_id, category_id, depth) as (
                    select pc.product_id, pc.category_id, 0 from product_categories pc where pc.product_id in (%s)
                    union all
                    select a.product_id, c.parent_id, a.depth + 1
                      from anc a join categories c on c.id = a.category_id
                     where c.parent_id is not null and a.depth < 20)
                select product_id, category_id from anc
                """.formatted(placeholders(productIds.size())),
                rs -> {
                    categoriesOfProduct.computeIfAbsent(rs.getObject("product_id", UUID.class), k -> new HashSet<>())
                        .add(rs.getObject("category_id", UUID.class));
                }, productIds.toArray());
        }

        Map<UUID, Targeting> result = new HashMap<>();
        productOf.forEach((variantId, productId) -> result.put(variantId,
            new Targeting(variantId, productId, brandOf.get(variantId), categoriesOfProduct.getOrDefault(productId, Set.of()))));
        return result;
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }
}
