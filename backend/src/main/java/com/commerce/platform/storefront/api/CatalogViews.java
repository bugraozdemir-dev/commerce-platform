package com.commerce.platform.storefront.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Müşteriye açık katalog yanıt tipleri. Tutarlar KDV dahil kuruş; fiyat LİSTE fiyatıdır (kampanya yansımaz). */
public final class CatalogViews {

    private CatalogViews() {}

    public record CategoryItem(UUID id, String name, String slug, UUID parentId, int sortOrder) {}

    public record BrandItem(String name, String slug, long productCount) {}

    /** priceMinor: en ucuz aktif varyantın fiyatı ("...'dan başlayan"). */
    public record ProductCard(UUID id, String name, String slug, String brand, String brandSlug, long priceMinor, Long compareAtPriceMinor,
                              String currency, boolean inStock, String imageUrl, String imageAlt) {}

    public record CategoryRef(String name, String slug) {}

    /** id: sepete eklerken kullanılan varyant kimliği. lowStock: kalan 1-5 adet. */
    public record VariantItem(UUID id, String sku, String name, Map<String, String> attributes, long priceMinor, Long compareAtPriceMinor,
                              String currency, boolean inStock, boolean lowStock) {}

    public record ImageItem(UUID id, String url, String alt, UUID variantId) {}

    public record ProductDetail(UUID id, String name, String slug, String description, String brand, String brandSlug, List<CategoryRef> categories,
                                List<VariantItem> variants, List<ImageItem> images, Instant updatedAt) {}
}
