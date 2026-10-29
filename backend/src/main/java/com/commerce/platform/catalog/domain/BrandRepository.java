package com.commerce.platform.catalog.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BrandRepository extends JpaRepository<Brand, UUID> {
    Optional<Brand> findByNormalizedName(String normalizedName);
    List<Brand> findAllByOrderByNameAsc();
}
