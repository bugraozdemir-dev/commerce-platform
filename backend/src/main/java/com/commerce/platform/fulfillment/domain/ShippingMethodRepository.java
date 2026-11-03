package com.commerce.platform.fulfillment.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ShippingMethodRepository extends JpaRepository<ShippingMethod, UUID> {
    boolean existsByCode(String code);
    List<ShippingMethod> findAllByOrderBySortOrderAscNameAsc();
    List<ShippingMethod> findByActiveTrueOrderBySortOrderAscBaseFeeMinorAsc();
}
