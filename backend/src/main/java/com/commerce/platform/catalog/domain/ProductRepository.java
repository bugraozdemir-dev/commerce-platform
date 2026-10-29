package com.commerce.platform.catalog.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {
    boolean existsBySlug(String slug);
    boolean existsBySlugAndIdNot(String slug, UUID id);

    long countByBrandId(UUID brandId);

    @Query("select p.brandId, count(p) from Product p where p.brandId is not null group by p.brandId")
    List<Object[]> countByBrand();

    /** Marka birleştirme: tek UPDATE ile tüm ürünleri hedef markaya taşır. */
    @Modifying
    @Query("update Product p set p.brandId = :target, p.updatedAt = :now where p.brandId = :source")
    int moveBrand(@Param("source") UUID source, @Param("target") UUID target, @Param("now") Instant now);
}
