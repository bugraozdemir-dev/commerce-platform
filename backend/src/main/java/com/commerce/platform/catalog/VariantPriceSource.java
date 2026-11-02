package com.commerce.platform.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * Varyantların KAYITLI liste fiyatı. Yalnızca `pricing` modülü bunu yorumlamalı (ADR-0010);
 * diğer modüller fiyatı pricing'ten alır.
 */
@Service
public class VariantPriceSource {

    public record ListPrice(UUID variantId, long priceMinor, String currency, BigDecimal taxRatePercent) {}

    private final JdbcTemplate jdbc;

    VariantPriceSource(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, ListPrice> listPrices(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return Map.of();
        }
        String in = String.join(",", Collections.nCopies(variantIds.size(), "?"));
        Map<UUID, ListPrice> result = new HashMap<>();
        jdbc.query("select id, price_minor, currency, tax_rate_percent from product_variants where id in (" + in + ")",
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                result.put(id, new ListPrice(id, rs.getLong("price_minor"), rs.getString("currency"),
                    rs.getBigDecimal("tax_rate_percent")));
            }, variantIds.toArray());
        return result;
    }
}
