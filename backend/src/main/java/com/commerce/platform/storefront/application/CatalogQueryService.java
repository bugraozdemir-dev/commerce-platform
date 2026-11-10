package com.commerce.platform.storefront.application;

import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.ImageUrls;
import com.commerce.platform.shared.PageResponse;
import com.commerce.platform.storefront.api.CatalogViews;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

/** Müşteriye açık, salt okunur katalog sorguları (ADR-0028). */
@Service
@Transactional(readOnly = true)
public class CatalogQueryService {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {};
    private static final int LOW_STOCK_MAX = 5;

    /** Görünür kategoriler: kendisi ve tüm ataları aktif ('union': olası döngüde bile biter). */
    private static final String VISIBLE = """
        with recursive vis as (
            select id, parent_id from categories where parent_id is null and is_active
            union
            select c.id, c.parent_id from categories c join vis v on c.parent_id = v.id where c.is_active) """;

    private static final String CORE = " from products p "
        + "join lateral (select pv.price_minor, pv.compare_at_price_minor, pv.currency from product_variants pv "
        + "where pv.product_id = p.id and pv.status = 'ACTIVE' order by pv.price_minor, pv.id limit 1) cv on true "
        + "left join lateral (select true as in_stock from inventory_items i join warehouses w on w.id = i.warehouse_id and w.is_active "
        + "join product_variants pv2 on pv2.id = i.variant_id and pv2.status = 'ACTIVE' "
        + "where pv2.product_id = p.id and i.on_hand - i.reserved > 0 limit 1) st on true ";

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    CatalogQueryService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public List<CatalogViews.CategoryItem> categories() {
        return jdbc.query(VISIBLE + "select c.id, c.name, c.slug, c.parent_id, c.sort_order from categories c "
                + "where c.id in (select id from vis) order by c.sort_order, c.name",
            (rs, i) -> new CatalogViews.CategoryItem(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("slug"),
                rs.getObject("parent_id", UUID.class), rs.getInt("sort_order")));
    }

    public List<CatalogViews.BrandItem> brands() {
        return jdbc.query("select b.name, b.slug, count(*) as n from brands b join products p on p.brand_id = b.id and p.status = 'ACTIVE' "
                + "where b.is_active and exists (select 1 from product_variants v where v.product_id = p.id and v.status = 'ACTIVE') "
                + "group by b.id, b.name, b.slug order by b.name",
            (rs, i) -> new CatalogViews.BrandItem(rs.getString("name"), rs.getString("slug"), rs.getLong("n")));
    }

    public PageResponse<CatalogViews.ProductCard> products(String categorySlug, String brandSlug, String q, Long minPrice, Long maxPrice,
                                                           boolean inStock, String sort, int page, int size) {
        if ((minPrice != null && minPrice < 0) || (maxPrice != null && maxPrice < 0)) {
            throw ApiException.badRequest("INVALID_PRICE_FILTER", "Fiyat sınırı negatif olamaz.");
        }
        String order = switch (sort == null ? "newest" : sort) {
            case "newest" -> "p.created_at desc, p.id";
            case "price_asc" -> "cv.price_minor, p.id";
            case "price_desc" -> "cv.price_minor desc, p.id";
            case "name" -> "lower(p.name), p.id";
            default -> throw ApiException.badRequest("INVALID_SORT", "Geçersiz sıralama: newest, price_asc, price_desc, name.");
        };
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 48);

        List<Object> args = new ArrayList<>();
        String prefix = "";
        StringBuilder where = new StringBuilder(" where p.status = 'ACTIVE'");
        if (categorySlug != null && !categorySlug.isBlank()) {
            UUID categoryId = visibleCategoryId(categorySlug.trim());
            prefix = "with recursive tree as (select cast(? as uuid) as id union select c.id from categories c "
                + "join tree t on c.parent_id = t.id where c.is_active) ";
            args.add(categoryId); // WITH'teki parametre metinde ilk sırada
            where.append(" and exists (select 1 from product_categories pc where pc.product_id = p.id and pc.category_id in (select id from tree))");
        }
        if (brandSlug != null && !brandSlug.isBlank()) {
            where.append(" and exists (select 1 from brands bf where bf.id = p.brand_id and bf.slug = ? and bf.is_active)");
            args.add(brandSlug.trim());
        }
        if (q != null && !q.isBlank()) {
            String t = q.trim();
            t = t.length() > 100 ? t.substring(0, 100) : t;
            where.append(" and p.name ilike ? escape '\\'");
            args.add("%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (minPrice != null) {
            where.append(" and cv.price_minor >= ?");
            args.add(minPrice);
        }
        if (maxPrice != null) {
            where.append(" and cv.price_minor <= ?");
            args.add(maxPrice);
        }
        if (inStock) {
            where.append(" and st.in_stock is not null");
        }

        Long total = jdbc.queryForObject(prefix + "select count(*)" + CORE + where, Long.class, args.toArray());
        long totalElements = total == null ? 0 : total;

        List<Object> listArgs = new ArrayList<>(args);
        listArgs.add(safeSize);
        listArgs.add(safePage * safeSize);
        List<CatalogViews.ProductCard> items = jdbc.query(prefix + "select p.id, p.name, p.slug, b.name as brand_name, b.slug as brand_slug, "
                + "cv.price_minor, cv.compare_at_price_minor, cv.currency, st.in_stock, img.id as image_id, img.alt_text" + CORE
                + "left join brands b on b.id = p.brand_id and b.is_active "
                + "left join lateral (select im.id, im.alt_text from product_images im where im.product_id = p.id "
                + "order by (im.variant_id is not null), im.sort_order, im.created_at, im.id limit 1) img on true"
                + where + " order by " + order + " limit ? offset ?",
            (rs, i) -> {
                UUID imageId = rs.getObject("image_id", UUID.class);
                return new CatalogViews.ProductCard(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("slug"),
                    rs.getString("brand_name"), rs.getString("brand_slug"), rs.getLong("price_minor"),
                    rs.getObject("compare_at_price_minor", Long.class), rs.getString("currency"), rs.getBoolean("in_stock"),
                    imageId == null ? null : ImageUrls.of(imageId), rs.getString("alt_text"));
            }, listArgs.toArray());
        return new PageResponse<>(items, safePage, safeSize, totalElements, (int) Math.ceil(totalElements / (double) safeSize));
    }

    public CatalogViews.ProductDetail product(String slug) {
        record Head(UUID id, String name, String slug, String description, String brand, String brandSlug, OffsetDateTime updatedAt) {}
        Head head = jdbc.query("select p.id, p.name, p.slug, p.description, p.updated_at, b.name as brand_name, b.slug as brand_slug "
                    + "from products p left join brands b on b.id = p.brand_id and b.is_active where p.slug = ? and p.status = 'ACTIVE'",
                (rs, i) -> new Head(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("slug"), rs.getString("description"),
                    rs.getString("brand_name"), rs.getString("brand_slug"), rs.getObject("updated_at", OffsetDateTime.class)), slug)
            .stream().findFirst().orElseThrow(() -> ApiException.notFound("Ürün"));

        List<CatalogViews.VariantItem> variants = jdbc.query("""
            select v.id, v.sku, v.name, v.attributes::text as attributes, v.price_minor, v.compare_at_price_minor, v.currency,
                   coalesce((select sum(i.on_hand - i.reserved) from inventory_items i join warehouses w on w.id = i.warehouse_id and w.is_active
                              where i.variant_id = v.id), 0) as available
              from product_variants v where v.product_id = ? and v.status = 'ACTIVE' order by v.created_at, v.id""",
            (rs, i) -> {
                long available = rs.getLong("available");
                return new CatalogViews.VariantItem(rs.getObject("id", UUID.class), rs.getString("sku"), rs.getString("name"),
                    attributes(rs.getString("attributes")), rs.getLong("price_minor"), rs.getObject("compare_at_price_minor", Long.class),
                    rs.getString("currency"), available > 0, available > 0 && available <= LOW_STOCK_MAX);
            }, head.id());
        if (variants.isEmpty()) {
            throw ApiException.notFound("Ürün"); // satılabilir varyantı olmayan ürün vitrinde yok
        }
        List<CatalogViews.ImageItem> images = jdbc.query("select id, alt_text, variant_id from product_images where product_id = ? "
                + "order by sort_order, created_at, id",
            (rs, i) -> new CatalogViews.ImageItem(rs.getObject("id", UUID.class), ImageUrls.of(rs.getObject("id", UUID.class)),
                rs.getString("alt_text"), rs.getObject("variant_id", UUID.class)), head.id());
        List<CatalogViews.CategoryRef> categories = jdbc.query(VISIBLE + "select c.name, c.slug from product_categories pc "
                + "join categories c on c.id = pc.category_id where pc.product_id = ? and c.id in (select id from vis) order by c.sort_order, c.name",
            (rs, i) -> new CatalogViews.CategoryRef(rs.getString("name"), rs.getString("slug")), head.id());
        return new CatalogViews.ProductDetail(head.id(), head.name(), head.slug(), head.description(), head.brand(), head.brandSlug(),
            categories, variants, images, head.updatedAt() == null ? null : head.updatedAt().toInstant());
    }

    /** Görselin depolama anahtarı; yalnızca yayındaki ürünün görseli (taslak/arşiv ürünün görseli sızmaz). */
    public Optional<String> publicImageKey(UUID imageId) {
        return jdbc.queryForList("select im.storage_key from product_images im join products p on p.id = im.product_id "
            + "where im.id = ? and p.status = 'ACTIVE'", String.class, imageId).stream().findFirst();
    }

    private UUID visibleCategoryId(String slug) {
        return jdbc.queryForList(VISIBLE + "select c.id from categories c where c.slug = ? and c.id in (select id from vis)", UUID.class, slug)
            .stream().findFirst().orElseThrow(() -> ApiException.notFound("Kategori"));
    }

    private Map<String, String> attributes(String json) {
        try {
            return mapper.readValue(json, ATTRIBUTES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Varyant özellikleri okunamadı", e);
        }
    }
}
