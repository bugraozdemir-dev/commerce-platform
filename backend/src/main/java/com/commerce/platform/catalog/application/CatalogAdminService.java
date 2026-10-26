package com.commerce.platform.catalog.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.api.CategoryRequest;
import com.commerce.platform.catalog.api.CategoryResponse;
import com.commerce.platform.catalog.api.ProductCreateRequest;
import com.commerce.platform.catalog.api.ProductResponse;
import com.commerce.platform.catalog.api.ProductSummary;
import com.commerce.platform.catalog.api.ProductUpdateRequest;
import com.commerce.platform.catalog.api.VariantRequest;
import com.commerce.platform.catalog.api.VariantResponse;
import com.commerce.platform.catalog.api.VariantUpdateRequest;
import com.commerce.platform.catalog.domain.Category;
import com.commerce.platform.catalog.domain.CategoryRepository;
import com.commerce.platform.catalog.domain.Product;
import com.commerce.platform.catalog.domain.ProductRepository;
import com.commerce.platform.catalog.domain.ProductStatus;
import com.commerce.platform.catalog.domain.ProductVariant;
import com.commerce.platform.catalog.domain.ProductVariantRepository;
import com.commerce.platform.catalog.domain.VariantStatus;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PageResponse;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CatalogAdminService {

    private final CategoryRepository categories;
    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final AdminAuditService audit;

    CatalogAdminService(CategoryRepository categories, ProductRepository products,
                        ProductVariantRepository variants, AdminAuditService audit) {
        this.categories = categories;
        this.products = products;
        this.variants = variants;
        this.audit = audit;
    }

    // ---------- kategoriler
    public CategoryResponse createCategory(AdminPrincipal admin, CategoryRequest r) {
        if (categories.existsBySlug(r.slug())) {
            throw ApiException.conflict("SLUG_TAKEN", "Bu slug başka bir kategoride kullanılıyor.");
        }
        ensureParentExists(r.parentId());
        Category c = categories.save(new Category(r.name().trim(), r.slug(), r.parentId(), r.sortOrder(), r.active()));
        audit.record(admin, "CATEGORY_CREATED", "CATEGORY", c.getId().toString(), Map.of("slug", c.getSlug()));
        return toResponse(c);
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categories.findAllByOrderBySortOrderAscNameAsc().stream().map(CatalogAdminService::toResponse).toList();
    }

    public CategoryResponse updateCategory(AdminPrincipal admin, UUID id, CategoryRequest r) {
        Category c = categories.findById(id).orElseThrow(() -> ApiException.notFound("Kategori"));
        if (categories.existsBySlugAndIdNot(r.slug(), id)) {
            throw ApiException.conflict("SLUG_TAKEN", "Bu slug başka bir kategoride kullanılıyor.");
        }
        ensureParentExists(r.parentId());
        ensureNoCycle(id, r.parentId());
        c.update(r.name().trim(), r.slug(), r.parentId(), r.sortOrder(), r.active());
        categories.save(c);
        audit.record(admin, "CATEGORY_UPDATED", "CATEGORY", id.toString(), Map.of("slug", c.getSlug()));
        return toResponse(c);
    }

    private void ensureParentExists(UUID parentId) {
        if (parentId != null && !categories.existsById(parentId)) {
            throw ApiException.badRequest("PARENT_NOT_FOUND", "Üst kategori bulunamadı.");
        }
    }

    /** Kategori kendi alt dalının altına taşınamaz. */
    private void ensureNoCycle(UUID id, UUID parentId) {
        UUID cursor = parentId;
        for (int depth = 0; cursor != null && depth < 50; depth++) {
            if (cursor.equals(id)) {
                throw ApiException.badRequest("CATEGORY_CYCLE", "Kategori kendi alt kategorisinin altına taşınamaz.");
            }
            cursor = categories.findById(cursor).map(Category::getParentId).orElse(null);
        }
    }

    // ---------- ürünler
    public ProductResponse createProduct(AdminPrincipal admin, ProductCreateRequest r) {
        if (products.existsBySlug(r.slug())) {
            throw ApiException.conflict("SLUG_TAKEN", "Bu slug başka bir üründe kullanılıyor.");
        }
        Set<String> skus = new HashSet<>();
        for (VariantRequest v : r.variants()) {
            if (!skus.add(v.sku())) {
                throw ApiException.badRequest("DUPLICATE_SKU_IN_REQUEST", "Aynı SKU istekte birden fazla kez geçiyor: " + v.sku());
            }
            ensureSkuFree(v.sku());
            ensureComparePrice(v.priceMinor(), v.compareAtPriceMinor());
        }
        ensureCategoriesExist(r.categoryIds());

        Product p = new Product(r.name().trim(), r.slug(), r.description(), r.brand());
        p.replaceCategories(r.categoryIds());
        p = products.save(p);
        List<ProductVariant> saved = new ArrayList<>();
        for (VariantRequest v : r.variants()) {
            saved.add(variants.save(newVariant(p.getId(), v)));
        }
        audit.record(admin, "PRODUCT_CREATED", "PRODUCT", p.getId().toString(),
            Map.of("slug", p.getSlug(), "variantCount", saved.size()));
        return toResponse(p, saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductSummary> listProducts(String q, ProductStatus status, int page, int size) {
        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (status != null) {
                ps.add(cb.equal(root.get("status"), status));
            }
            if (q != null && !q.isBlank()) {
                String escaped = q.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                ps.add(cb.like(cb.lower(root.get("name")), "%" + escaped + "%", '\\'));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        return PageResponse.of(products.findAll(spec, pr), p ->
            new ProductSummary(p.getId(), p.getName(), p.getSlug(), p.getBrand(), p.getStatus().name(), p.getCreatedAt()));
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID id) {
        Product p = products.findById(id).orElseThrow(() -> ApiException.notFound("Ürün"));
        return toResponse(p, variants.findByProductIdOrderByCreatedAtAsc(id));
    }

    public ProductResponse updateProduct(AdminPrincipal admin, UUID id, ProductUpdateRequest r) {
        Product p = products.findById(id).orElseThrow(() -> ApiException.notFound("Ürün"));
        if (products.existsBySlugAndIdNot(r.slug(), id)) {
            throw ApiException.conflict("SLUG_TAKEN", "Bu slug başka bir üründe kullanılıyor.");
        }
        if (r.status() == ProductStatus.ACTIVE && !variants.existsByProductIdAndStatus(id, VariantStatus.ACTIVE)) {
            throw ApiException.badRequest("NO_ACTIVE_VARIANT", "Yayınlamak için en az bir aktif varyant gerekli.");
        }
        ensureCategoriesExist(r.categoryIds());
        ProductStatus before = p.getStatus();
        p.update(r.name().trim(), r.slug(), r.description(), r.brand(), r.status());
        p.replaceCategories(r.categoryIds());
        products.save(p);
        audit.record(admin, "PRODUCT_UPDATED", "PRODUCT", id.toString(),
            Map.of("statusBefore", before.name(), "statusAfter", r.status().name()));
        return toResponse(p, variants.findByProductIdOrderByCreatedAtAsc(id));
    }

    public VariantResponse addVariant(AdminPrincipal admin, UUID productId, VariantRequest r) {
        if (!products.existsById(productId)) {
            throw ApiException.notFound("Ürün");
        }
        ensureSkuFree(r.sku());
        ensureComparePrice(r.priceMinor(), r.compareAtPriceMinor());
        ProductVariant v = variants.save(newVariant(productId, r));
        audit.record(admin, "VARIANT_CREATED", "VARIANT", v.getId().toString(), Map.of("sku", v.getSku()));
        return toResponse(v);
    }

    public VariantResponse updateVariant(AdminPrincipal admin, UUID variantId, VariantUpdateRequest r) {
        ProductVariant v = variants.findById(variantId).orElseThrow(() -> ApiException.notFound("Varyant"));
        ensureComparePrice(r.priceMinor(), r.compareAtPriceMinor());
        long priceBefore = v.getPriceMinor();
        v.update(r.name().trim(), r.attributes(), r.priceMinor(), r.compareAtPriceMinor(), r.taxRatePercent(),
            r.barcode(), r.weightGrams(), r.status());
        variants.save(v);
        audit.record(admin, "VARIANT_UPDATED", "VARIANT", variantId.toString(),
            Map.of("sku", v.getSku(), "priceBeforeMinor", priceBefore, "priceAfterMinor", r.priceMinor()));
        return toResponse(v);
    }

    // ---------- yardımcılar
    private void ensureSkuFree(String sku) {
        if (variants.existsBySku(sku)) {
            throw ApiException.conflict("SKU_TAKEN", "Bu SKU zaten kullanılıyor: " + sku);
        }
    }

    private static void ensureComparePrice(long price, Long compareAt) {
        if (compareAt != null && compareAt <= price) {
            throw ApiException.badRequest("INVALID_COMPARE_PRICE", "Karşılaştırma fiyatı satış fiyatından büyük olmalı.");
        }
    }

    private void ensureCategoriesExist(Set<UUID> ids) {
        if (ids != null && !ids.isEmpty() && categories.findAllById(ids).size() != ids.size()) {
            throw ApiException.badRequest("CATEGORY_NOT_FOUND", "Kategori listesinde bulunamayan kayıt var.");
        }
    }

    private static ProductVariant newVariant(UUID productId, VariantRequest v) {
        return new ProductVariant(productId, v.sku(), v.name().trim(), v.attributes(), v.priceMinor(),
            v.compareAtPriceMinor(), v.taxRatePercent(), v.barcode(), v.weightGrams());
    }

    private static CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getSlug(), c.getParentId(), c.getSortOrder(), c.isActive());
    }

    private static VariantResponse toResponse(ProductVariant v) {
        return new VariantResponse(v.getId(), v.getProductId(), v.getSku(), v.getName(), v.getAttributes(),
            v.getPriceMinor(), v.getCompareAtPriceMinor(), v.getCurrency(), v.getTaxRatePercent(),
            v.getBarcode(), v.getWeightGrams(), v.getStatus().name());
    }

    private static ProductResponse toResponse(Product p, List<ProductVariant> vs) {
        return new ProductResponse(p.getId(), p.getName(), p.getSlug(), p.getDescription(), p.getBrand(),
            p.getStatus().name(), new HashSet<>(p.getCategoryIds()),
            vs.stream().map(CatalogAdminService::toResponse).toList(), p.getCreatedAt());
    }
}
