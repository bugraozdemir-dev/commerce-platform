package com.commerce.platform.admin.application;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Provisioning için: admin_users boşsa ve env verilmişse ilk OWNER hesabını oluşturur. Parola loglanmaz. */
@Component
class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final AdminUserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    AdminBootstrapRunner(AdminUserRepository users, PasswordEncoder encoder,
                         @Value("${app.admin.bootstrap.email:}") String email,
                         @Value("${app.admin.bootstrap.password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || users.count() > 0) {
            return;
        }
        if (password.length() < 12) {
            throw new IllegalStateException("ADMIN_BOOTSTRAP_PASSWORD en az 12 karakter olmalı");
        }
        users.save(new AdminUser(email.trim(), encoder.encode(password), AdminRole.OWNER));
        log.info("İlk admin (OWNER) oluşturuldu: {}", email.trim().toLowerCase());
    }
}
