package com.commerce.platform.catalog.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.api.BrandRequest;
import com.commerce.platform.catalog.api.BrandResponse;
import com.commerce.platform.catalog.api.BrandUpdateRequest;
import com.commerce.platform.catalog.domain.Brand;
import com.commerce.platform.catalog.domain.BrandNames;
import com.commerce.platform.catalog.domain.BrandRepository;
import com.commerce.platform.catalog.domain.ProductRepository;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class BrandAdminService {

    private final BrandRepository brands;
    private final ProductRepository products;
    private final AdminAuditService audit;

    BrandAdminService(BrandRepository brands, ProductRepository products, AdminAuditService audit) {
        this.brands = brands;
        this.products = products;
        this.audit = audit;
    }

    public BrandResponse create(AdminPrincipal admin, BrandRequest r) {
        String name = r.name().trim();
        requireValidName(name);
        brands.findByNormalizedName(BrandNames.normalize(name)).ifPresent(existing -> {
            throw ApiException.conflict("BRAND_EXISTS", "Bu marka zaten var: " + existing.getName());
        });
        Brand b = brands.save(new Brand(name));
        audit.record(admin, "BRAND_CREATED", "BRAND", b.getId().toString(), Map.of("name", b.getName()));
        return toResponse(b, 0);
    }

    @Transactional(readOnly = true)
    public List<BrandResponse> list() {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : products.countByBrand()) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        return brands.findAllByOrderByNameAsc().stream()
            .map(b -> toResponse(b, counts.getOrDefault(b.getId(), 0L)))
            .toList();
    }

    /** Yeniden adlandırma (örn. "mavi" -> "Mavi") ve aktif/pasif. Başka bir markayla çakışamaz. */
    public BrandResponse update(AdminPrincipal admin, UUID id, BrandUpdateRequest r) {
        Brand b = brands.findById(id).orElseThrow(() -> ApiException.notFound("Marka"));
        String name = r.name().trim();
        requireValidName(name);
        brands.findByNormalizedName(BrandNames.normalize(name))
            .filter(other -> !other.getId().equals(id))
            .ifPresent(other -> {
                throw ApiException.conflict("BRAND_EXISTS", "Bu marka zaten var: " + other.getName());
            });
        String before = b.getName();
        b.rename(name);
        b.setActive(r.active());
        brands.save(b);
        audit.record(admin, "BRAND_UPDATED", "BRAND", id.toString(),
            Map.of("nameBefore", before, "nameAfter", b.getName(), "active", r.active()));
        return toResponse(b, products.countByBrandId(id));
    }

    /** Kaynak markanın tüm ürünlerini hedefe taşır ve kaynak markayı siler. */
    public BrandResponse merge(AdminPrincipal admin, UUID sourceId, UUID targetId) {
        if (sourceId.equals(targetId)) {
            throw ApiException.badRequest("SAME_BRAND", "Marka kendisiyle birleştirilemez.");
        }
        Brand source = brands.findById(sourceId).orElseThrow(() -> ApiException.notFound("Kaynak marka"));
        Brand target = brands.findById(targetId).orElseThrow(() -> ApiException.notFound("Hedef marka"));
        if (!target.isActive()) {
            throw ApiException.badRequest("BRAND_INACTIVE", "Pasif markaya birleştirilemez.");
        }
        int moved = products.moveBrand(sourceId, targetId, Instant.now());
        brands.delete(source);
        audit.record(admin, "BRAND_MERGED", "BRAND", targetId.toString(),
            Map.of("source", source.getName(), "target", target.getName(), "movedProducts", moved));
        return toResponse(target, products.countByBrandId(targetId));
    }

    private static void requireValidName(String name) {
        if (BrandNames.normalize(name).isEmpty()) {
            throw ApiException.badRequest("INVALID_BRAND_NAME", "Marka adı en az bir harf veya rakam içermeli.");
        }
    }

    private static BrandResponse toResponse(Brand b, long productCount) {
        return new BrandResponse(b.getId(), b.getName(), b.getSlug(), b.isActive(), productCount);
    }
}
