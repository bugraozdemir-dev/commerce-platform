package com.commerce.platform.admin.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {

    Optional<AdminUser> findByEmail(String email);

    /** Atomik: sayaç artar, eşik aşılırsa aynı UPDATE içinde kilitlenir (yarış yok). */
    @Transactional
    @Modifying
    @Query(value = """
        update admin_users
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
        update admin_users
           set failed_login_count = 0, locked_until = null, last_login_at = now(), updated_at = now()
         where id = :id
        """, nativeQuery = true)
    int markLoginSuccess(@Param("id") UUID id);
}
