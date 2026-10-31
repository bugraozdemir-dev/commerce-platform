package com.commerce.platform.catalog.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {
    boolean existsBySku(String sku);
    boolean existsByProductIdAndStatus(UUID productId, VariantStatus status);
    long countByProductIdAndStatus(UUID productId, VariantStatus status);
    List<ProductVariant> findByProductIdOrderByCreatedAtAsc(UUID productId);
}
