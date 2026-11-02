package com.commerce.platform.identity.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Atomik: sayaç artar, eşik aşılırsa aynı UPDATE içinde kilitlenir (admin ile aynı yöntem). */
    @Transactional
    @Modifying
    @Query(value = """
        update customers
           set failed_login_count = failed_login_count + 1,
               locked_until = case when failed_login_count + 1 >= :max
                                   then cast(:until as timestamptz) else locked_until end,
               updated_at = now()
         where email = :email
        """, nativeQuery = true)
    int registerFailure(@Param("email") String email, @Param("max") int max, @Param("until") Instant until);

    @Transactional
    @Modifying
    @Query(value = """
        update customers
           set failed_login_count = 0, locked_until = null, last_login_at = now(), updated_at = now()
         where id = :id
        """, nativeQuery = true)
    int markLoginSuccess(@Param("id") UUID id);

    /** Müşteri satırını kilitler: aynı müşterinin eşzamanlı adres/sepet işlemleri sıraya girer. */
    @Query(value = "select id from customers where id = :id for update", nativeQuery = true)
    Optional<UUID> lockById(@Param("id") UUID id);
}
