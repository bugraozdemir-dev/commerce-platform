package com.commerce.platform.catalog.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {
    boolean existsBySku(String sku);
    boolean existsByProductIdAndStatus(UUID productId, VariantStatus status);
    List<ProductVariant> findByProductIdOrderByCreatedAtAsc(UUID productId);
}
