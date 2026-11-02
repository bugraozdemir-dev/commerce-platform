package com.commerce.platform.catalog;

import com.commerce.platform.catalog.domain.ProductVariantRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Diğer modüllerin (inventory, cart vb.) catalog'a erişim noktası; repository'ler dışarı açılmaz. */
@Service
public class VariantLookup {

    /** Sepet gibi ekranlarda göstermek için gereken bilgiler. Fiyat YOKTUR (fiyat için bkz. pricing modülü). */
    public record VariantInfo(UUID variantId, UUID productId, String productName, String productSlug, String sku,
                              String variantName, Map<String, String> attributes, boolean sellable) {}

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {};

    private final ProductVariantRepository variants;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    VariantLookup(ProductVariantRepository variants, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.variants = variants;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public boolean exists(UUID variantId) {
        return variants.existsById(variantId);
    }

    /** Satılabilir = varyant ACTIVE ve ürün ACTIVE. Bulunamayan kimlikler sonuçta yer almaz. */
    public Map<UUID, VariantInfo> describe(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return Map.of();
        }
        String in = String.join(",", Collections.nCopies(variantIds.size(), "?"));
        Map<UUID, VariantInfo> result = new HashMap<>();
        jdbc.query("""
            select v.id, v.product_id, p.name as product_name, p.slug as product_slug, v.sku, v.name as variant_name,
                   v.attributes::text as attrs, (v.status = 'ACTIVE' and p.status = 'ACTIVE') as sellable
              from product_variants v join products p on p.id = v.product_id
             where v.id in (""" + in + ")",
            rs -> {
                try {
                    UUID id = rs.getObject("id", UUID.class);
                    result.put(id, new VariantInfo(id, rs.getObject("product_id", UUID.class), rs.getString("product_name"),
                        rs.getString("product_slug"), rs.getString("sku"), rs.getString("variant_name"),
                        mapper.readValue(rs.getString("attrs"), ATTRIBUTES), rs.getBoolean("sellable")));
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("Varyant özellikleri okunamadı", e);
                }
            }, variantIds.toArray());
        return result;
    }
}
