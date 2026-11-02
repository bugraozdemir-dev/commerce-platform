package com.commerce.platform.inventory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Aktif depolardaki toplam kullanılabilir stok (eldeki - rezerve). Stoku olmayan varyant 0 döner. */
@Service
public class StockAvailability {

    private final JdbcTemplate jdbc;

    StockAvailability(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Integer> availableByVariant(Collection<UUID> variantIds) {
        Map<UUID, Integer> result = new HashMap<>();
        variantIds.forEach(id -> result.put(id, 0));
        if (variantIds.isEmpty()) {
            return result;
        }
        String in = String.join(",", Collections.nCopies(variantIds.size(), "?"));
        jdbc.query("""
            select i.variant_id, sum(i.on_hand - i.reserved) as available
              from inventory_items i join warehouses w on w.id = i.warehouse_id and w.is_active
             where i.variant_id in (""" + in + ") group by i.variant_id",
            rs -> {
                result.put(rs.getObject("variant_id", UUID.class), Math.max(0, rs.getInt("available")));
            }, variantIds.toArray());
        return result;
    }
}
