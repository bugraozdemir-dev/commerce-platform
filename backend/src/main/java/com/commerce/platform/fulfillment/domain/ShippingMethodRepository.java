package com.commerce.platform.fulfillment.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ShippingMethodRepository extends JpaRepository<ShippingMethod, UUID> {
    boolean existsByCode(String code);
    List<ShippingMethod> findAllByOrderBySortOrderAscNameAsc();
    List<ShippingMethod> findByActiveTrueOrderBySortOrderAscBaseFeeMinorAsc();

    /** Yeni bir varsayılan atanmadan önce çağrılır (aynı işlemde): tek varsayılan kuralı. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ShippingMethod m set m.defaultMethod = false where m.defaultMethod = true")
    int clearDefault();
}
