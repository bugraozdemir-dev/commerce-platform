package com.commerce.platform.identity.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, UUID> {

    List<CustomerAddress> findByCustomerIdOrderByDefaultAddressDescCreatedAtAsc(UUID customerId);

    /** Sahiplik kontrolü sorgunun içinde: başkasının adresi hiç bulunamaz. */
    Optional<CustomerAddress> findByIdAndCustomerId(UUID id, UUID customerId);

    long countByCustomerId(UUID customerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update customer_addresses set is_default = false, updated_at = now() "
        + "where customer_id = :customerId and is_default", nativeQuery = true)
    int clearDefault(@Param("customerId") UUID customerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update customer_addresses set is_default = true, updated_at = now() "
        + "where id = :id and customer_id = :customerId", nativeQuery = true)
    int markDefault(@Param("id") UUID id, @Param("customerId") UUID customerId);

    /** Varsayılan adres silinince en son güncellenen adresi varsayılan yapar (adres kalmadıysa hiçbir şey yapmaz). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update customer_addresses set is_default = true, updated_at = now() where id = ("
        + "select id from customer_addresses where customer_id = :customerId "
        + "order by updated_at desc, created_at desc limit 1)", nativeQuery = true)
    int promoteLatest(@Param("customerId") UUID customerId);
}
